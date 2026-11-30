package com.example.latent.data

import android.content.Context
import com.example.latent.model.BlockedAppConfig
import com.example.latent.model.CompetitorMember
import com.example.latent.model.FocusSession
import com.example.latent.model.FocusTag
import com.example.latent.model.FriendLiveStatus
import com.example.latent.model.LatentPersistedState
import com.example.latent.model.NudgeNotification
import com.example.latent.model.SessionComment
import com.example.latent.model.SessionVisibility
import com.example.latent.model.StickerStyle
import com.example.latent.model.StudyGroup
import com.example.latent.model.TagHourSlice
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.model.defaultBlockedApps
import com.example.latent.model.defaultTags
import com.example.latent.util.Formatters
import com.example.latent.widget.LatentWidgetUpdater
import com.example.latent.widget.WidgetLeaderRow
import com.example.latent.widget.WidgetSnapshot
import com.example.latent.widget.WidgetSnapshotStore
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.firestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Calendar
import java.util.Locale
import java.util.UUID

class LatentRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val db = Firebase.firestore
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var activeUid: String? = null
    private var userDocReg: ListenerRegistration? = null
    private var sessionsReg: ListenerRegistration? = null
    private var nudgesReg: ListenerRegistration? = null
    private val groupRegs = mutableMapOf<String, MutableList<ListenerRegistration>>()
    private val feedByGroup = mutableMapOf<String, List<FocusSession>>()
    private val pendingDeleteIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingUploadIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    private val _state = MutableStateFlow(LatentPersistedState())
    val state: StateFlow<LatentPersistedState> = _state.asStateFlow()

    private val _feedSessions = MutableStateFlow<List<FocusSession>>(emptyList())
    val feedSessions: StateFlow<List<FocusSession>> = _feedSessions.asStateFlow()

    private val _liveFriends = MutableStateFlow<List<FriendLiveStatus>>(emptyList())
    val liveFriends: StateFlow<List<FriendLiveStatus>> = _liveFriends.asStateFlow()

    private val _activeNudge = MutableStateFlow<NudgeNotification?>(null)
    val activeNudge: StateFlow<NudgeNotification?> = _activeNudge.asStateFlow()

    private val _isCheckingOnboarding = MutableStateFlow(false)
    val isCheckingOnboarding: StateFlow<Boolean> = _isCheckingOnboarding.asStateFlow()

    fun bindUser(user: FirebaseUser?) {
        val nextUid = user?.uid
        if (nextUid == activeUid && nextUid != null) return

        clearListeners()
        activeUid = nextUid
        feedByGroup.clear()
        pendingDeleteIds.clear()
        pendingUploadIds.clear()
        _feedSessions.value = emptyList()
        _liveFriends.value = emptyList()
        _activeNudge.value = null

        if (user == null) {
            _state.value = LatentPersistedState()
            _isCheckingOnboarding.value = false
            WidgetSnapshotStore.save(context, WidgetSnapshot(isSignedIn = false))
            LatentWidgetUpdater.refreshAll(context)
            return
        }

        val uid = user.uid
        val defaultHandle = deriveHandle(user)
        val displayName = user.displayName.orEmpty()
        val email = user.email.orEmpty()
        val photoUrl = user.photoUrl?.toString().orEmpty()

        // 1. Load user's isolated local cache (or start with a clean blank canvas)
        val cachedOrNull = loadLocalUserState(uid)
        val localCached = cachedOrNull ?: LatentPersistedState.blankForUser(
            uid = uid,
            handle = defaultHandle,
            displayName = displayName,
            email = email,
            photoUrl = photoUrl,
        )
        _state.value = localCached
        persistLocalState(uid, localCached)
        rebuildCombinedFeed()

        _isCheckingOnboarding.value = !localCached.onboardingCompleted
        // 2. Ensure remote Firestore user doc exists and start real-time listeners
        scope.launch {
            ensureUserDocumentExists(user, localCached)
            _isCheckingOnboarding.value = false
        }
        startUserListeners(uid)
    }

    fun timelapseDirFor(sessionId: String): File {
        val uidFolder = activeUid ?: "anon"
        return File(context.filesDir, "timelapses/$uidFolder/$sessionId").apply { mkdirs() }
    }

    fun tickLiveFriends() {
        val groups = _state.value.groups
        val now = System.currentTimeMillis()
        val liveList = groups
            .flatMap { it.members }
            .filter { !it.isCurrentUser && it.isLive && it.liveStartedAtMillis != null }
            .distinctBy { it.uid }
            .map { m ->
                val elapsed = ((now - (m.liveStartedAtMillis ?: now)) / 1000L).toInt().coerceAtLeast(0)
                FriendLiveStatus(
                    uid = m.uid,
                    handle = m.handle,
                    avatarColorHex = m.avatarColorHex,
                    tag = m.liveTag ?: "Focus",
                    elapsedSeconds = elapsed,
                    isCameraOn = true,
                )
            }
        _liveFriends.value = liveList
    }

    fun setLiveRecordingStatus(isLive: Boolean, tag: String?, startedAtMillis: Long?) {
        val uid = activeUid ?: return
        val groupIds = _state.value.groupIds
        groupIds.forEach { gid ->
            db.collection("groups").document(gid)
                .collection("members").document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "handle" to _state.value.userHandle,
                        "isLive" to isLive,
                        "liveTag" to tag,
                        "liveStartedAtMillis" to startedAtMillis,
                    ),
                    SetOptions.merge(),
                )
        }
    }

    fun dismissNudge() {
        val uid = activeUid
        val nudge = _activeNudge.value
        _activeNudge.value = null
        if (uid != null && nudge != null && nudge.id.isNotBlank()) {
            db.collection("users").document(uid)
                .collection("nudges").document(nudge.id)
                .update("read", true)
        }
    }

    fun showTransientBanner(senderHandle: String, message: String) {
        _activeNudge.value = NudgeNotification(
            id = "",
            senderHandle = senderHandle,
            message = message,
            timeLabel = "now",
        )
    }

    fun saveCompletedSession(
        tag: FocusTag,
        durationSeconds: Int,
        startedAtMillis: Long,
        visibility: SessionVisibility,
        isCameraOn: Boolean,
        framePaths: List<String>,
        caption: String = "",
    ): FocusSession {
        val uid = activeUid.orEmpty()
        val id = "usr-${UUID.randomUUID().toString().take(8)}"
        val current = _state.value
        val activeGroupId = current.activeGroupId.takeIf { it.isNotBlank() }

        val session = FocusSession(
            id = id,
            userUid = uid,
            userHandle = current.userHandle,
            avatarColorHex = current.userAvatarColorHex,
            tag = tag.name,
            tagColorHex = tag.colorHex,
            durationSeconds = durationSeconds.coerceAtLeast(1),
            startedAtMillis = startedAtMillis,
            dateLabel = Formatters.formatDateLabel(startedAtMillis),
            visibility = visibility,
            isCameraOn = isCameraOn,
            framePaths = framePaths,
            syntheticSceneSeed = (startedAtMillis % 6).toInt(),
            caption = caption,
            groupId = if (visibility == SessionVisibility.GROUP) activeGroupId else null,
            createdAtMillis = System.currentTimeMillis(),
        )

        updateAndPersist { st ->
            val updatedSessions = listOf(session) + st.sessions
            val streak = computeDailyStreak(updatedSessions)
            st.copy(
                sessions = updatedSessions,
                streakWeeks = streak,
            )
        }
        rebuildCombinedFeed()

        if (uid.isNotBlank()) {
            pendingUploadIds.add(session.id)
            scope.launch {
                try {
                    db.collection("users").document(uid)
                        .collection("sessions").document(session.id)
                        .set(sessionToFirestoreMap(session, uid))
                        .await()
                    pendingUploadIds.remove(session.id)

                    db.collection("users").document(uid)
                        .update(
                            mapOf(
                                "streakWeeks" to _state.value.streakWeeks,
                                "updatedAtMillis" to System.currentTimeMillis(),
                            )
                        )

                    if (_state.value.groupIds.isNotEmpty()) {
                        syncMyGroupMemberStats(uid)
                    }
                    if (visibility == SessionVisibility.GROUP && current.groupIds.isNotEmpty()) {
                        val targetGroupId = activeGroupId ?: current.groupIds.first()
                        db.collection("groups").document(targetGroupId)
                            .collection("feed").document(session.id)
                            .set(sessionToGroupFeedMap(session, uid))
                    } else {
                        setLiveRecordingStatus(false, null, null)
                    }
                } catch (_: Exception) {
                    pendingUploadIds.remove(session.id)
                }
            }
        }
        return session
    }

    fun updateSessionEdits(
        sessionId: String,
        stickerStyle: StickerStyle,
        timerOverlayStyle: TimerOverlayStyle,
        trimStartFrac: Float,
        trimEndFrac: Float,
        playbackSpeed: Float,
        visibility: SessionVisibility,
        caption: String,
        lockAfterSave: Boolean = false,
    ) {
        val previous = _state.value.sessions.find { it.id == sessionId }
        if (previous?.isEditLocked == true) return
        val existingFeed = _feedSessions.value.find { it.id == sessionId }
        updateAndPersist { st ->
            val fallbackGid = st.activeGroupId.takeIf { it.isNotBlank() } ?: st.groupIds.firstOrNull()
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) {
                        val nextGroupId = if (visibility == SessionVisibility.GROUP) (s.groupId ?: fallbackGid) else null
                        val preservedKudosUids = existingFeed?.kudosUids?.takeIf { it.isNotEmpty() } ?: s.kudosUids
                        val preservedComments = existingFeed?.comments?.takeIf { it.isNotEmpty() } ?: s.comments
                        s.copy(
                            stickerStyle = stickerStyle,
                            timerOverlayStyle = timerOverlayStyle,
                            trimStartFrac = trimStartFrac,
                            trimEndFrac = trimEndFrac,
                            playbackSpeed = playbackSpeed,
                            visibility = visibility,
                            caption = caption,
                            groupId = nextGroupId,
                            isEditLocked = lockAfterSave || s.isEditLocked,
                            kudosUids = preservedKudosUids,
                            kudosCount = preservedKudosUids.size,
                            hasUserKudos = existingFeed?.hasUserKudos ?: s.hasUserKudos,
                            comments = preservedComments,
                        )
                    } else s
                }
            )
        }
        val updated = _state.value.sessions.find { it.id == sessionId }
        if (visibility != SessionVisibility.GROUP) {
            previous?.groupId?.let { prevGid ->
                feedByGroup[prevGid] = feedByGroup[prevGid]?.filterNot { it.id == sessionId } ?: emptyList()
            }
        } else if (updated != null && updated.groupId != null) {
            val gid = updated.groupId
            val currentList = feedByGroup[gid].orEmpty()
            if (currentList.any { it.id == sessionId }) {
                feedByGroup[gid] = currentList.map { f ->
                    if (f.id == sessionId) {
                        f.copy(
                            stickerStyle = stickerStyle,
                            timerOverlayStyle = timerOverlayStyle,
                            trimStartFrac = trimStartFrac,
                            trimEndFrac = trimEndFrac,
                            playbackSpeed = playbackSpeed,
                            caption = caption,
                        )
                    } else f
                }
            }
        }
        rebuildCombinedFeed()

        val uid = activeUid ?: return
        val finalUpdated = updated ?: return
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .collection("sessions").document(sessionId)
                    .set(sessionToFirestoreMap(finalUpdated, uid), SetOptions.merge())

                val gid = finalUpdated.groupId ?: previous?.groupId ?: _state.value.activeGroupId.takeIf { it.isNotBlank() }
                if (gid != null) {
                    val feedRef = db.collection("groups").document(gid)
                        .collection("feed").document(sessionId)
                    if (visibility == SessionVisibility.GROUP) {
                        val existingSnap = runCatching { feedRef.get().await() }.getOrNull()
                        if (existingSnap != null && existingSnap.exists()) {
                            // Update only visual/caption fields so likes (kudosUids) & comments stay untouched
                            feedRef.update(
                                mapOf(
                                    "userHandle" to finalUpdated.userHandle.take(40),
                                    "avatarColorHex" to finalUpdated.avatarColorHex,
                                    "tag" to finalUpdated.tag.take(40),
                                    "tagColorHex" to finalUpdated.tagColorHex,
                                    "stickerStyle" to finalUpdated.stickerStyle.name,
                                    "timerOverlayStyle" to finalUpdated.timerOverlayStyle.name,
                                    "caption" to finalUpdated.caption.take(500),
                                )
                            )
                        } else {
                            feedRef.set(sessionToGroupFeedMap(finalUpdated, uid))
                        }
                    } else {
                        feedRef.delete()
                    }
                }
            } catch (_: Exception) {
            }
        }
    }

    /** Delete a session owned by the current user from local state, Firestore user doc, and group feed. */
    fun deleteSession(session: FocusSession) {
        val uid = activeUid ?: return
        pendingDeleteIds.add(session.id)
        pendingUploadIds.remove(session.id)

        // 1. Remove from local state & cached group feeds immediately
        feedByGroup.forEach { (gid, list) ->
            feedByGroup[gid] = list.filterNot { it.id == session.id }
        }
        updateAndPersist { st ->
            val updatedSessions = st.sessions.filter { it.id != session.id }
            st.copy(
                sessions = updatedSessions,
                streakWeeks = computeDailyStreak(updatedSessions),
            )
        }
        rebuildCombinedFeed()

        // 2. Clean up local frames & remove from Firestore
        scope.launch {
            try {
                session.framePaths.forEach { path ->
                    runCatching { File(path).delete() }
                }
                // Delete from user's sessions subcollection
                db.collection("users").document(uid)
                    .collection("sessions").document(session.id)
                    .delete()
                    .await()

                // Update streak on user doc
                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "streakWeeks" to _state.value.streakWeeks,
                            "updatedAtMillis" to System.currentTimeMillis(),
                        )
                    )

                // Delete from group feed if it was shared to a group
                val gid = session.groupId
                if (!gid.isNullOrBlank()) {
                    db.collection("groups").document(gid)
                        .collection("feed").document(session.id)
                        .delete()
                        .await()
                }

                // Update group member stats
                if (_state.value.groupIds.isNotEmpty()) {
                    syncMyGroupMemberStats(uid)
                }
            } catch (_: Exception) {
            } finally {
                pendingDeleteIds.remove(session.id)
            }
        }
    }

    fun toggleKudos(session: FocusSession) {
        val uid = activeUid ?: return
        val currentlyLiked = session.kudosUids.contains(uid) || session.hasUserKudos
        val nextUids = if (currentlyLiked) {
            session.kudosUids - uid
        } else {
            (session.kudosUids + uid).distinct()
        }

        // Update local copy if owned
        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == session.id) {
                        s.copy(
                            kudosUids = nextUids,
                            hasUserKudos = !currentlyLiked,
                            kudosCount = nextUids.size,
                        )
                    } else s
                }
            )
        }
        val gid = session.groupId
        if (gid != null) {
            feedByGroup[gid] = feedByGroup[gid].orEmpty().map { f ->
                if (f.id == session.id) {
                    f.copy(
                        kudosUids = nextUids,
                        hasUserKudos = !currentlyLiked,
                        kudosCount = nextUids.size,
                    )
                } else f
            }
        }
        rebuildCombinedFeed()

        if (gid == null) return
        db.collection("groups").document(gid)
            .collection("feed").document(session.id)
            .update("kudosUids", nextUids)
    }

    fun addComment(session: FocusSession, text: String) {
        val uid = activeUid ?: return
        val trimmed = text.trim().take(280)
        if (trimmed.isEmpty()) return
        val handle = _state.value.userHandle
        val comment = SessionComment(
            id = UUID.randomUUID().toString().take(8),
            authorUid = uid,
            authorHandle = handle,
            text = trimmed,
            timestampLabel = "just now",
        )

        val nextComments = session.comments + comment
        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == session.id) s.copy(comments = nextComments) else s
                }
            )
        }
        val gid = session.groupId
        if (gid != null) {
            feedByGroup[gid] = feedByGroup[gid].orEmpty().map { f ->
                if (f.id == session.id) f.copy(comments = nextComments) else f
            }
        }
        rebuildCombinedFeed()

        if (gid == null) return
        val commentsPayload = nextComments.map {
            mapOf(
                "id" to it.id,
                "authorUid" to it.authorUid,
                "authorHandle" to it.authorHandle,
                "text" to it.text,
                "timestampLabel" to it.timestampLabel,
            )
        }
        db.collection("groups").document(gid)
            .collection("feed").document(session.id)
            .update("comments", commentsPayload)
    }

    fun nudgeCompetitor(groupId: String, target: CompetitorMember) {
        val uid = activeUid ?: return
        val myHandle = _state.value.userHandle
        updateAndPersist { st ->
            st.copy(
                groups = st.groups.map { g ->
                    if (g.id != groupId) g
                    else g.copy(
                        members = g.members.map { m ->
                            if (m.uid == target.uid) m.copy(nudgedToday = true) else m
                        }
                    )
                }
            )
        }
        showTransientBanner(myHandle, "You nudged @${target.handle} to lock in")

        if (target.uid.isNotBlank() && target.uid != uid) {
            val nudgeId = UUID.randomUUID().toString().take(12)
            db.collection("users").document(target.uid)
                .collection("nudges").document(nudgeId)
                .set(
                    mapOf(
                        "id" to nudgeId,
                        "senderUid" to uid,
                        "senderHandle" to myHandle,
                        "message" to "$myHandle nudged you to lock in",
                        "timeLabel" to "now",
                        "createdAtMillis" to System.currentTimeMillis(),
                        "read" to false,
                    )
                )
            db.collection("groups").document(groupId)
                .collection("members").document(target.uid)
                .update("nudgedToday", true)
        }
    }

    fun selectGroup(groupId: String) {
        updateAndPersist { it.copy(activeGroupId = groupId) }
    }

    /** Delete a study group owned by the current user from local state and Firestore. */
    fun deleteStudyGroup(group: StudyGroup) {
        val uid = activeUid ?: return
        if (group.ownerUid.isNotBlank() && group.ownerUid != uid) return

        groupRegs.remove(group.id)?.forEach { it.remove() }
        feedByGroup.remove(group.id)

        updateAndPersist { st ->
            val remainingGroups = st.groups.filterNot { it.id == group.id }
            val remainingIds = st.groupIds.filterNot { it == group.id }
            val nextActive = if (st.activeGroupId == group.id) {
                remainingGroups.firstOrNull()?.id.orEmpty()
            } else {
                st.activeGroupId
            }
            st.copy(
                groups = remainingGroups,
                groupIds = remainingIds,
                activeGroupId = nextActive,
            )
        }
        rebuildCombinedFeed()

        scope.launch {
            try {
                db.collection("groups").document(group.id).delete().await()
                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "groupIds" to _state.value.groupIds,
                            "updatedAtMillis" to System.currentTimeMillis(),
                        )
                    )
            } catch (_: Exception) {
            }
        }
    }

    fun createStudyGroup(name: String) {
        val uid = activeUid ?: return
        val clean = name.trim()
        if (clean.isEmpty()) return

        val st = _state.value
        val code = (clean.filter { it.isLetterOrDigit() }.take(3).ifEmpty { "LAT" }.uppercase(Locale.US)) +
            "-" + (100..999).random()
        val groupId = "grp-${UUID.randomUUID().toString().take(8)}"
        val now = System.currentTimeMillis()

        val meMember = buildMyMemberSnapshot(uid, st)
        val newGroup = StudyGroup(
            id = groupId,
            name = clean,
            dateRangeLabel = "THIS WEEK",
            inviteCode = code,
            ownerUid = uid,
            memberUids = listOf(uid),
            createdAtMillis = now,
            members = listOf(meMember),
        )

        updateAndPersist { cur ->
            val nextGroupIds = (cur.groupIds + groupId).distinct()
            cur.copy(
                groups = listOf(newGroup) + cur.groups,
                groupIds = nextGroupIds,
                activeGroupId = groupId,
            )
        }

        scope.launch {
            try {
                db.collection("groups").document(groupId)
                    .set(
                        mapOf(
                            "id" to groupId,
                            "name" to clean,
                            "dateRangeLabel" to "THIS WEEK",
                            "inviteCode" to code,
                            "ownerUid" to uid,
                            "memberUids" to listOf(uid),
                            "createdAtMillis" to now,
                        )
                    )
                    .await()

                db.collection("groups").document(groupId)
                    .collection("members").document(uid)
                    .set(memberToFirestoreMap(meMember))
                    .await()

                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "groupIds" to _state.value.groupIds,
                            "updatedAtMillis" to System.currentTimeMillis(),
                        )
                    )
                ensureGroupListeners(_state.value.groupIds)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun joinStudyGroupByCode(rawCode: String): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        val code = rawCode.trim().uppercase(Locale.US)
        if (code.length < 3) return Result.failure(IllegalArgumentException("Enter a valid invite code"))

        return runCatching {
            val snap = db.collection("groups")
                .whereEqualTo("inviteCode", code)
                .limit(1)
                .get()
                .await()

            val doc = snap.documents.firstOrNull()
                ?: error("No study group found with invite code $code")
            val groupId = doc.id
            val groupName = doc.getString("name") ?: "Study group"

            val existingMembers = (doc.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
            if (!existingMembers.contains(uid)) {
                db.collection("groups").document(groupId)
                    .update("memberUids", FieldValue.arrayUnion(uid))
                    .await()
            }

            val meMember = buildMyMemberSnapshot(uid, _state.value)
            db.collection("groups").document(groupId)
                .collection("members").document(uid)
                .set(memberToFirestoreMap(meMember))
                .await()

            val nextGroupIds = (_state.value.groupIds + groupId).distinct()
            updateAndPersist { cur ->
                cur.copy(groupIds = nextGroupIds, activeGroupId = groupId)
            }

            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "groupIds" to nextGroupIds,
                        "updatedAtMillis" to System.currentTimeMillis(),
                    )
                )
            ensureGroupListeners(nextGroupIds)
            groupName
        }
    }

    fun selectTag(tagName: String) {
        updateAndPersist { it.copy(selectedTagName = tagName) }
        syncUserSettingsToCloud()
    }

    fun addCustomTag(name: String, colorHex: Long) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        updateAndPersist { st ->
            if (st.tags.any { it.name.equals(clean, ignoreCase = true) }) {
                st.copy(selectedTagName = clean)
            } else {
                st.copy(
                    tags = st.tags + FocusTag(clean, colorHex),
                    selectedTagName = clean,
                )
            }
        }
        syncUserSettingsToCloud()
    }

    fun selectVisibility(visibility: SessionVisibility) {
        updateAndPersist { it.copy(selectedVisibility = visibility) }
        syncUserSettingsToCloud()
    }

    fun normalizeHandle(raw: String): String =
        raw.trim()
            .lowercase(Locale.US)
            .removePrefix("@")
            .replace(Regex("[^a-z0-9._]"), "")
            .take(24)

    /** Check whether a handle is unclaimed or already owned by the current user. */
    suspend fun isHandleAvailable(rawHandle: String): Boolean {
        val clean = normalizeHandle(rawHandle)
        if (clean.length < 3) return false
        val uid = activeUid
        return runCatching {
            val snap = db.collection("handles").document(clean).get().await()
            !snap.exists() || snap.getString("ownerUid") == uid
        }.getOrDefault(false)
    }

    /** Generate a unique, focus-themed handle that is not yet claimed in Firestore. */
    suspend fun generateUniqueHandle(): String {
        val adjectives = listOf(
            "locked", "steady", "golden", "midnight", "focused",
            "silent", "deep", "amber", "calm", "sharp", "lunar", "solar",
        )
        val nouns = listOf(
            "scholar", "owl", "coder", "monk", "fox", "spark",
            "builder", "mind", "wolf", "zen", "pilot", "sage",
        )
        val uid = activeUid
        repeat(8) { attempt ->
            val adj = adjectives.random()
            val noun = nouns.random()
            val num = (10..999).random()
            val candidate = if (attempt < 4) "${adj}_${noun}$num" else "${adj}_${noun}_${(1000..9999).random()}"
            val clean = normalizeHandle(candidate)
            if (clean.length >= 3) {
                val snap = runCatching { db.collection("handles").document(clean).get().await() }.getOrNull()
                if (snap == null || !snap.exists() || snap.getString("ownerUid") == uid) {
                    return clean
                }
            }
        }
        return "user_${UUID.randomUUID().toString().take(6)}"
    }

    /** Atomically reserve a handle on a first-come, first-served basis in Firestore `handles/{handle}`. */
    suspend fun claimUniqueHandle(rawHandle: String): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        val clean = normalizeHandle(rawHandle)
        if (clean.length < 3) {
            return Result.failure(IllegalArgumentException("Handle must be at least 3 characters (letters, numbers, . or _)."))
        }

        val currentHandle = normalizeHandle(_state.value.userHandle)
        return runCatching {
            db.runTransaction { tx ->
                val newRef = db.collection("handles").document(clean)
                val newSnap = tx.get(newRef)
                if (newSnap.exists()) {
                    val owner = newSnap.getString("ownerUid")
                    if (owner != uid) {
                        throw IllegalStateException("@$clean is already taken. Try another or generate one.")
                    }
                }

                if (currentHandle.isNotBlank() && currentHandle != clean && currentHandle.length >= 3) {
                    val oldRef = db.collection("handles").document(currentHandle)
                    val oldSnap = tx.get(oldRef)
                    if (oldSnap.exists() && oldSnap.getString("ownerUid") == uid) {
                        tx.delete(oldRef)
                    }
                }

                if (!newSnap.exists()) {
                    tx.set(
                        newRef,
                        mapOf(
                            "handle" to clean,
                            "ownerUid" to uid,
                            "createdAtMillis" to System.currentTimeMillis(),
                        ),
                    )
                }

                val userRef = db.collection("users").document(uid)
                tx.set(
                    userRef,
                    mapOf(
                        "handle" to clean,
                        "updatedAtMillis" to System.currentTimeMillis(),
                    ),
                    SetOptions.merge(),
                )
            }.await()

            updateAndPersist { it.copy(userHandle = clean) }
            if (_state.value.groupIds.isNotEmpty()) {
                syncMyGroupMemberStats(uid)
            }
            clean
        }
    }

    /** Complete first-time onboarding: claim unique handle atomically and store Name, DOB & Terms consent. */
    suspend fun completeOnboarding(
        fullName: String,
        dateOfBirth: String,
        rawHandle: String,
        acceptedTerms: Boolean,
    ): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        val cleanName = fullName.trim().take(80)
        if (cleanName.length < 2) {
            return Result.failure(IllegalArgumentException("Please enter your name."))
        }
        val cleanDob = dateOfBirth.trim().take(20)
        if (cleanDob.isBlank()) {
            return Result.failure(IllegalArgumentException("Please select your date of birth."))
        }
        if (!acceptedTerms) {
            return Result.failure(IllegalArgumentException("Please agree to the Terms & Conditions to continue."))
        }

        val handleResult = claimUniqueHandle(rawHandle)
        val claimedHandle = handleResult.getOrElse { return Result.failure(it) }
        val now = System.currentTimeMillis()

        return runCatching {
            db.collection("users").document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "handle" to claimedHandle,
                        "fullName" to cleanName,
                        "displayName" to cleanName,
                        "dateOfBirth" to cleanDob,
                        "acceptedTerms" to true,
                        "acceptedTermsAtMillis" to now,
                        "onboardingCompleted" to true,
                        "updatedAtMillis" to now,
                    ),
                    SetOptions.merge(),
                )
                .await()

            updateAndPersist {
                it.copy(
                    userHandle = claimedHandle,
                    fullName = cleanName,
                    displayName = cleanName,
                    dateOfBirth = cleanDob,
                    acceptedTerms = true,
                    acceptedTermsAtMillis = now,
                    onboardingCompleted = true,
                )
            }
            claimedHandle
        }
    }

    fun updateSettings(
        userHandle: String? = null,
        goalMinutes: Int? = null,
        pomodoroFocusMinutes: Int? = null,
        pomodoroBreakMinutes: Int? = null,
        autoDimEnabled: Boolean? = null,
        pauseOnAppSwitch: Boolean? = null,
        appBlockerEnabled: Boolean? = null,
    ) {
        updateAndPersist { st ->
            val newHandle = userHandle?.trim()?.lowercase()?.replace("@", "")
                ?.take(40)?.ifEmpty { st.userHandle } ?: st.userHandle
            st.copy(
                userHandle = newHandle,
                goalMinutes = goalMinutes ?: st.goalMinutes,
                pomodoroFocusMinutes = pomodoroFocusMinutes ?: st.pomodoroFocusMinutes,
                pomodoroBreakMinutes = pomodoroBreakMinutes ?: st.pomodoroBreakMinutes,
                autoDimEnabled = autoDimEnabled ?: st.autoDimEnabled,
                pauseOnAppSwitch = pauseOnAppSwitch ?: st.pauseOnAppSwitch,
                appBlockerEnabled = appBlockerEnabled ?: st.appBlockerEnabled,
            )
        }
        syncUserSettingsToCloud()
        val uid = activeUid
        if (uid != null && _state.value.groupIds.isNotEmpty()) {
            scope.launch { syncMyGroupMemberStats(uid) }
        }
    }

    fun toggleBlockedApp(packageName: String, appName: String) {
        updateAndPersist { st ->
            val existing = st.blockedApps.find { it.packageName == packageName }
            val updated = if (existing != null) {
                st.blockedApps.map {
                    if (it.packageName == packageName) it.copy(isBlocked = !it.isBlocked) else it
                }
            } else {
                st.blockedApps + BlockedAppConfig(packageName, appName, true)
            }
            st.copy(blockedApps = updated)
        }
        syncUserSettingsToCloud()
    }

    fun computeHeatmapHours(sessions: List<FocusSession>): List<Float> {
        val cells = MutableList(63) { 0f }
        val todayCal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        // Align grid so the bottom row ends on Saturday of current week
        val todayDow = todayCal.get(Calendar.DAY_OF_WEEK) - 1 // 0=Sun..6=Sat
        val endOfGridCal = (todayCal.clone() as Calendar).apply {
            add(Calendar.DAY_OF_YEAR, 6 - todayDow)
        }
        val endDayMs = endOfGridCal.timeInMillis

        sessions.forEach { s ->
            val sCal = Calendar.getInstance().apply {
                timeInMillis = s.startedAtMillis
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val diffDays = ((endDayMs - sCal.timeInMillis) / 86_400_000L).toInt()
            val index = 62 - diffDays
            if (index in 0..62) {
                cells[index] = cells[index] + (s.durationSeconds / 3600f)
            }
        }
        return cells
    }

    /** Compute consecutive active focus days ending today (or yesterday if today has no session yet). */
    fun computeDailyStreak(sessions: List<FocusSession>): Int {
        if (sessions.isEmpty()) return 0
        val zone = ZoneId.systemDefault()
        val activeDays = sessions
            .filter { it.durationSeconds > 0 }
            .map { Instant.ofEpochMilli(it.startedAtMillis).atZone(zone).toLocalDate() }
            .toHashSet()
        if (activeDays.isEmpty()) return 0

        val today = LocalDate.now(zone)
        var cursor = when {
            today in activeDays -> today
            today.minusDays(1) in activeDays -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (cursor in activeDays) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    private fun startUserListeners(uid: String) {
        userDocReg = db.collection("users").document(uid)
            .addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) return@addSnapshotListener
                val handle = snap.getString("handle")
                val fullName = snap.getString("fullName")
                val dob = snap.getString("dateOfBirth")
                val acceptedTerms = snap.getBoolean("acceptedTerms")
                val acceptedTermsAt = snap.getLong("acceptedTermsAtMillis")
                val onboardingDone = snap.getBoolean("onboardingCompleted")
                val goal = snap.getLong("goalMinutes")?.toInt()
                val pomFocus = snap.getLong("pomodoroFocusMinutes")?.toInt()
                val pomBreak = snap.getLong("pomodoroBreakMinutes")?.toInt()
                val autoDim = snap.getBoolean("autoDimEnabled")
                val pauseSwitch = snap.getBoolean("pauseOnAppSwitch")
                val blockerOn = snap.getBoolean("appBlockerEnabled")
                val selectedTag = snap.getString("selectedTagName")
                val selectedVis = snap.getString("selectedVisibility")
                    ?.let { runCatching { SessionVisibility.valueOf(it) }.getOrNull() }
                val groupIds = (snap.get("groupIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

                val tags = (snap.get("tags") as? List<*>)?.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    val n = m["name"] as? String ?: return@mapNotNull null
                    val c = (m["colorHex"] as? Number)?.toLong() ?: 0xFFC2A24E
                    FocusTag(n, c)
                }

                val blocked = (snap.get("blockedApps") as? List<*>)?.mapNotNull { item ->
                    val m = item as? Map<*, *> ?: return@mapNotNull null
                    val pkg = m["packageName"] as? String ?: return@mapNotNull null
                    val app = m["appName"] as? String ?: pkg
                    val isBlk = m["isBlocked"] as? Boolean ?: false
                    BlockedAppConfig(pkg, app, isBlk)
                }

                updateAndPersist { st ->
                    st.copy(
                        userHandle = handle ?: st.userHandle,
                        fullName = fullName ?: st.fullName,
                        displayName = if (!fullName.isNullOrBlank()) fullName else st.displayName,
                        dateOfBirth = dob ?: st.dateOfBirth,
                        acceptedTerms = acceptedTerms ?: st.acceptedTerms,
                        acceptedTermsAtMillis = acceptedTermsAt ?: st.acceptedTermsAtMillis,
                        onboardingCompleted = onboardingDone ?: st.onboardingCompleted,
                        goalMinutes = goal ?: st.goalMinutes,
                        pomodoroFocusMinutes = pomFocus ?: st.pomodoroFocusMinutes,
                        pomodoroBreakMinutes = pomBreak ?: st.pomodoroBreakMinutes,
                        autoDimEnabled = autoDim ?: st.autoDimEnabled,
                        pauseOnAppSwitch = pauseSwitch ?: st.pauseOnAppSwitch,
                        appBlockerEnabled = blockerOn ?: st.appBlockerEnabled,
                        selectedTagName = selectedTag ?: st.selectedTagName,
                        selectedVisibility = selectedVis ?: st.selectedVisibility,
                        tags = if (!tags.isNullOrEmpty()) tags else st.tags,
                        blockedApps = if (!blocked.isNullOrEmpty()) blocked else st.blockedApps,
                        groupIds = groupIds,
                        activeGroupId = st.activeGroupId.ifBlank { groupIds.firstOrNull().orEmpty() },
                    )
                }
                ensureGroupListeners(groupIds)
            }

        sessionsReg = db.collection("users").document(uid).collection("sessions")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val localById = _state.value.sessions.associateBy { it.id }
                val remoteSessions = snap.documents.mapNotNull { doc ->
                    val id = doc.getString("id") ?: doc.id
                    val existing = localById[id]
                    val vis = doc.getString("visibility")
                        ?.let { runCatching { SessionVisibility.valueOf(it) }.getOrNull() }
                        ?: SessionVisibility.GROUP
                    val stkr = doc.getString("stickerStyle")
                        ?.let { runCatching { StickerStyle.valueOf(it) }.getOrNull() }
                        ?: StickerStyle.CLASSIC
                    val tmr = doc.getString("timerOverlayStyle")
                        ?.let { runCatching { TimerOverlayStyle.valueOf(it) }.getOrNull() }
                        ?: TimerOverlayStyle.NONE

                    FocusSession(
                        id = id,
                        userUid = doc.getString("userUid") ?: uid,
                        userHandle = doc.getString("userHandle") ?: _state.value.userHandle,
                        avatarColorHex = doc.getLong("avatarColorHex") ?: _state.value.userAvatarColorHex,
                        tag = doc.getString("tag") ?: "Focus",
                        tagColorHex = doc.getLong("tagColorHex") ?: 0xFFC2A24E,
                        durationSeconds = (doc.getLong("durationSeconds") ?: 0L).toInt(),
                        startedAtMillis = doc.getLong("startedAtMillis") ?: 0L,
                        dateLabel = doc.getString("dateLabel") ?: "",
                        visibility = vis,
                        isCameraOn = doc.getBoolean("isCameraOn") ?: true,
                        framePaths = existing?.framePaths ?: emptyList(),
                        syntheticSceneSeed = (doc.getLong("syntheticSceneSeed") ?: 0L).toInt(),
                        stickerStyle = stkr,
                        timerOverlayStyle = tmr,
                        trimStartFrac = (doc.getDouble("trimStartFrac") ?: 0.0).toFloat(),
                        trimEndFrac = (doc.getDouble("trimEndFrac") ?: 1.0).toFloat(),
                        playbackSpeed = (doc.getDouble("playbackSpeed") ?: 1.0).toFloat(),
                        caption = doc.getString("caption") ?: "",
                        groupId = existing?.groupId,
                        isEditLocked = existing?.isEditLocked ?: (vis != SessionVisibility.PRIVATE),
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L,
                    )
                }.filter { !pendingDeleteIds.contains(it.id) }
                    .sortedByDescending { it.startedAtMillis }

                updateAndPersist { st ->
                    val merged = if (remoteSessions.isNotEmpty() || !snap.metadata.isFromCache) {
                        // Keep only genuinely pending local uploads not yet reflected in Firestore
                        val remoteIds = remoteSessions.map { it.id }.toSet()
                        val unsyncedLocal = st.sessions.filter {
                            !remoteIds.contains(it.id) &&
                                !pendingDeleteIds.contains(it.id) &&
                                pendingUploadIds.contains(it.id)
                        }
                        (unsyncedLocal + remoteSessions).sortedByDescending { it.startedAtMillis }
                    } else {
                        st.sessions.filter { !pendingDeleteIds.contains(it.id) }
                    }
                    st.copy(
                        sessions = merged,
                        streakWeeks = computeDailyStreak(merged),
                    )
                }
                rebuildCombinedFeed()
            }

        nudgesReg = db.collection("users").document(uid).collection("nudges")
            .whereEqualTo("read", false)
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val latest = snap.documents
                    .sortedByDescending { it.getLong("createdAtMillis") ?: 0L }
                    .firstOrNull() ?: return@addSnapshotListener
                _activeNudge.value = NudgeNotification(
                    id = latest.id,
                    senderUid = latest.getString("senderUid") ?: "",
                    senderHandle = latest.getString("senderHandle") ?: "",
                    message = latest.getString("message") ?: "Someone nudged you to lock in",
                    timeLabel = latest.getString("timeLabel") ?: "now",
                )
            }
    }

    private fun ensureGroupListeners(groupIds: List<String>) {
        val removed = groupRegs.keys - groupIds.toSet()
        removed.forEach { gid ->
            groupRegs.remove(gid)?.forEach { it.remove() }
            feedByGroup.remove(gid)
        }
        groupIds.forEach { gid ->
            if (groupRegs.containsKey(gid)) return@forEach
            val regs = mutableListOf<ListenerRegistration>()

            regs += db.collection("groups").document(gid)
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    if (!snap.exists()) {
                        if (!snap.metadata.isFromCache) {
                            groupRegs.remove(gid)?.forEach { it.remove() }
                            feedByGroup.remove(gid)
                            updateAndPersist { st ->
                                val nextGroups = st.groups.filterNot { it.id == gid }
                                val nextIds = st.groupIds.filterNot { it == gid }
                                val nextActive = if (st.activeGroupId == gid) nextGroups.firstOrNull()?.id.orEmpty() else st.activeGroupId
                                st.copy(groups = nextGroups, groupIds = nextIds, activeGroupId = nextActive)
                            }
                            rebuildCombinedFeed()
                        }
                        return@addSnapshotListener
                    }
                    val group = StudyGroup(
                        id = snap.getString("id") ?: snap.id,
                        name = snap.getString("name") ?: "Study group",
                        dateRangeLabel = snap.getString("dateRangeLabel") ?: "THIS WEEK",
                        inviteCode = snap.getString("inviteCode") ?: "",
                        ownerUid = snap.getString("ownerUid") ?: "",
                        memberUids = (snap.get("memberUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList(),
                        createdAtMillis = snap.getLong("createdAtMillis") ?: 0L,
                        members = _state.value.groups.find { it.id == gid }?.members ?: emptyList(),
                    )
                    updateAndPersist { st ->
                        val others = st.groups.filterNot { it.id == gid }
                        st.copy(groups = (others + group).sortedBy { it.createdAtMillis })
                    }
                }

            regs += db.collection("groups").document(gid).collection("members")
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    val uid = activeUid
                    val members = snap.documents.map { doc ->
                        val memberUid = doc.getString("uid") ?: doc.id
                        val daily = (doc.get("dailyHours") as? List<*>)?.map { (it as? Number)?.toFloat() ?: 0f }
                            ?: List(7) { 0f }
                        val slices = (doc.get("tagBreakdown") as? List<*>)?.mapNotNull { raw ->
                            val m = raw as? Map<*, *> ?: return@mapNotNull null
                            TagHourSlice(
                                tag = m["tag"] as? String ?: "Focus",
                                hours = (m["hours"] as? Number)?.toFloat() ?: 0f,
                                colorHex = (m["colorHex"] as? Number)?.toLong() ?: 0xFFC2A24E,
                            )
                        } ?: emptyList()

                        CompetitorMember(
                            uid = memberUid,
                            handle = doc.getString("handle") ?: "user",
                            avatarColorHex = doc.getLong("avatarColorHex") ?: 0xFFE8C95F,
                            dailyHours = if (daily.size == 7) daily else List(7) { daily.getOrElse(it) { 0f } },
                            tagBreakdown = slices,
                            streakWeeks = (doc.getLong("streakWeeks") ?: 0L).toInt(),
                            nudgedToday = doc.getBoolean("nudgedToday") ?: false,
                            isCurrentUser = memberUid == uid,
                            activeToday = doc.getBoolean("activeToday") ?: false,
                            isLive = doc.getBoolean("isLive") ?: false,
                            liveTag = doc.getString("liveTag"),
                            liveStartedAtMillis = doc.getLong("liveStartedAtMillis"),
                        )
                    }
                    updateAndPersist { st ->
                        st.copy(
                            groups = st.groups.map { g ->
                                if (g.id == gid) g.copy(members = members) else g
                            }
                        )
                    }
                    tickLiveFriends()
                }

            regs += db.collection("groups").document(gid).collection("feed")
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    val uid = activeUid.orEmpty()
                    val posts = snap.documents.map { doc ->
                        val kudosUids = (doc.get("kudosUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                        val comments = (doc.get("comments") as? List<*>)?.mapNotNull { raw ->
                            val m = raw as? Map<*, *> ?: return@mapNotNull null
                            SessionComment(
                                id = m["id"] as? String ?: "",
                                authorUid = m["authorUid"] as? String ?: "",
                                authorHandle = m["authorHandle"] as? String ?: "user",
                                text = m["text"] as? String ?: "",
                                timestampLabel = m["timestampLabel"] as? String ?: "",
                            )
                        } ?: emptyList()

                        FocusSession(
                            id = doc.getString("id") ?: doc.id,
                            userUid = doc.getString("authorUid") ?: "",
                            userHandle = doc.getString("userHandle") ?: "user",
                            avatarColorHex = doc.getLong("avatarColorHex") ?: 0xFFC2A24E,
                            tag = doc.getString("tag") ?: "Focus",
                            tagColorHex = doc.getLong("tagColorHex") ?: 0xFFC2A24E,
                            durationSeconds = (doc.getLong("durationSeconds") ?: 0L).toInt(),
                            startedAtMillis = doc.getLong("startedAtMillis") ?: 0L,
                            dateLabel = doc.getString("dateLabel") ?: "",
                            visibility = SessionVisibility.GROUP,
                            stickerStyle = doc.getString("stickerStyle")
                                ?.let { runCatching { StickerStyle.valueOf(it) }.getOrNull() }
                                ?: StickerStyle.CLASSIC,
                            timerOverlayStyle = doc.getString("timerOverlayStyle")
                                ?.let { runCatching { TimerOverlayStyle.valueOf(it) }.getOrNull() }
                                ?: TimerOverlayStyle.NONE,
                            caption = doc.getString("caption") ?: "",
                            kudosUids = kudosUids,
                            kudosCount = kudosUids.size,
                            hasUserKudos = kudosUids.contains(uid),
                            comments = comments,
                            groupId = gid,
                            isEditLocked = true,
                        )
                    }
                    feedByGroup[gid] = posts.filterNot { pendingDeleteIds.contains(it.id) }
                    val feedById = feedByGroup[gid].orEmpty().associateBy { it.id }
                    if (feedById.isNotEmpty()) {
                        updateAndPersist { st ->
                            st.copy(
                                sessions = st.sessions.map { s ->
                                    val f = feedById[s.id]
                                    if (f != null) {
                                        s.copy(
                                            kudosUids = f.kudosUids,
                                            kudosCount = f.kudosCount,
                                            hasUserKudos = f.hasUserKudos,
                                            comments = f.comments,
                                            groupId = gid,
                                        )
                                    } else s
                                }
                            )
                        }
                    }
                    rebuildCombinedFeed()
                }

            groupRegs[gid] = regs
        }
    }

    private fun rebuildCombinedFeed() {
        val localShared = _state.value.sessions.filter { it.visibility != SessionVisibility.PRIVATE }
        val groupShared = feedByGroup.values.flatten()
        val mergedById = linkedMapOf<String, FocusSession>()
        // Group feed holds shared kudos/comments metadata; merge with local frames if owned
        val localById = localShared.associateBy { it.id }
        groupShared.forEach { g ->
            val local = localById[g.id]
            mergedById[g.id] = if (local != null) {
                g.copy(
                    framePaths = local.framePaths,
                    trimStartFrac = local.trimStartFrac,
                    trimEndFrac = local.trimEndFrac,
                    playbackSpeed = local.playbackSpeed,
                    isCameraOn = local.isCameraOn,
                    syntheticSceneSeed = local.syntheticSceneSeed,
                )
            } else g
        }
        localShared.forEach { l ->
            if (!mergedById.containsKey(l.id)) mergedById[l.id] = l
        }
        _feedSessions.value = mergedById.values.sortedByDescending { it.startedAtMillis }
        syncWidgetSnapshot()
    }

    private suspend fun ensureUserDocumentExists(user: FirebaseUser, initial: LatentPersistedState) {
        try {
            val ref = db.collection("users").document(user.uid)
            val snap = ref.get().await()
            if (!snap.exists()) {
                ref.set(userStateToFirestoreMap(initial)).await()
            } else {
                val onboardingDone = snap.getBoolean("onboardingCompleted") ?: false
                val fullName = snap.getString("fullName").orEmpty()
                val dob = snap.getString("dateOfBirth").orEmpty()
                val accepted = snap.getBoolean("acceptedTerms") ?: false
                val acceptedAt = snap.getLong("acceptedTermsAtMillis") ?: 0L
                val handle = snap.getString("handle")
                updateAndPersist { st ->
                    st.copy(
                        userHandle = handle ?: st.userHandle,
                        fullName = if (fullName.isNotBlank()) fullName else st.fullName,
                        dateOfBirth = if (dob.isNotBlank()) dob else st.dateOfBirth,
                        acceptedTerms = accepted || st.acceptedTerms,
                        acceptedTermsAtMillis = if (acceptedAt > 0L) acceptedAt else st.acceptedTermsAtMillis,
                        onboardingCompleted = onboardingDone || st.onboardingCompleted,
                    )
                }
            }
        } catch (_: Exception) {
        }
    }

    private fun syncUserSettingsToCloud() {
        val uid = activeUid ?: return
        val st = _state.value
        scope.launch {
            try {
                db.collection("users").document(uid)
                    .set(userStateToFirestoreMap(st), SetOptions.merge())
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun syncMyGroupMemberStats(uid: String) {
        val st = _state.value
        val me = buildMyMemberSnapshot(uid, st)
        val payload = memberToFirestoreMap(me)
        st.groupIds.forEach { gid ->
            try {
                db.collection("groups").document(gid)
                    .collection("members").document(uid)
                    .set(payload, SetOptions.merge())
                    .await()
            } catch (_: Exception) {
            }
        }
    }

    private fun buildMyMemberSnapshot(uid: String, st: LatentPersistedState): CompetitorMember {
        val weekCal = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, Calendar.SUNDAY)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val weekStartMs = weekCal.timeInMillis
        val weekSessions = st.sessions.filter { it.startedAtMillis >= weekStartMs }

        val daily = MutableList(7) { 0f }
        val tagHours = linkedMapOf<String, Pair<Float, Long>>()
        weekSessions.forEach { s ->
            val cal = Calendar.getInstance().apply { timeInMillis = s.startedAtMillis }
            val dayIdx = (cal.get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
            val hrs = s.durationSeconds / 3600f
            daily[dayIdx] = daily[dayIdx] + hrs
            val prev = tagHours[s.tag]
            tagHours[s.tag] = ((prev?.first ?: 0f) + hrs) to s.tagColorHex
        }

        val todayIdx = (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
        return CompetitorMember(
            uid = uid,
            handle = st.userHandle,
            avatarColorHex = st.userAvatarColorHex,
            dailyHours = daily,
            tagBreakdown = tagHours.entries.map { TagHourSlice(it.key, it.value.first, it.value.second) },
            streakWeeks = st.streakWeeks,
            isCurrentUser = true,
            activeToday = daily[todayIdx] > 0f,
            isLive = false,
        )
    }

    private fun userStateToFirestoreMap(st: LatentPersistedState): Map<String, Any?> = mapOf(
        "uid" to st.uid,
        "handle" to st.userHandle.take(40).ifBlank { "user" },
        "fullName" to st.fullName.take(80),
        "dateOfBirth" to st.dateOfBirth.take(20),
        "acceptedTerms" to st.acceptedTerms,
        "acceptedTermsAtMillis" to st.acceptedTermsAtMillis,
        "onboardingCompleted" to st.onboardingCompleted,
        "displayName" to st.displayName.take(80),
        "email" to st.email,
        "photoUrl" to st.photoUrl,
        "avatarColorHex" to st.userAvatarColorHex,
        "goalMinutes" to st.goalMinutes.coerceIn(1, 1440),
        "pomodoroFocusMinutes" to st.pomodoroFocusMinutes.coerceIn(1, 240),
        "pomodoroBreakMinutes" to st.pomodoroBreakMinutes.coerceIn(1, 120),
        "autoDimEnabled" to st.autoDimEnabled,
        "pauseOnAppSwitch" to st.pauseOnAppSwitch,
        "appBlockerEnabled" to st.appBlockerEnabled,
        "selectedTagName" to st.selectedTagName.take(40),
        "selectedVisibility" to st.selectedVisibility.name,
        "tags" to st.tags.take(50).map { mapOf("name" to it.name, "colorHex" to it.colorHex) },
        "blockedApps" to st.blockedApps.take(100).map {
            mapOf("packageName" to it.packageName, "appName" to it.appName, "isBlocked" to it.isBlocked)
        },
        "groupIds" to st.groupIds.take(50),
        "streakWeeks" to st.streakWeeks.coerceIn(0, 1000),
        "createdAtMillis" to st.createdAtMillis,
        "updatedAtMillis" to System.currentTimeMillis(),
    )

    private fun sessionToFirestoreMap(s: FocusSession, uid: String): Map<String, Any> = mapOf(
        "id" to s.id,
        "userUid" to uid,
        "userHandle" to s.userHandle.take(40),
        "avatarColorHex" to s.avatarColorHex,
        "tag" to s.tag.take(40),
        "tagColorHex" to s.tagColorHex,
        "durationSeconds" to s.durationSeconds.coerceIn(0, 604800),
        "startedAtMillis" to s.startedAtMillis,
        "dateLabel" to s.dateLabel.take(64),
        "visibility" to s.visibility.name,
        "isCameraOn" to s.isCameraOn,
        "syntheticSceneSeed" to s.syntheticSceneSeed.coerceAtLeast(0),
        "stickerStyle" to s.stickerStyle.name,
        "timerOverlayStyle" to s.timerOverlayStyle.name,
        "trimStartFrac" to s.trimStartFrac.toDouble(),
        "trimEndFrac" to s.trimEndFrac.toDouble(),
        "playbackSpeed" to s.playbackSpeed.toDouble(),
        "caption" to s.caption.take(500),
        "createdAtMillis" to s.createdAtMillis,
    )

    private fun sessionToGroupFeedMap(s: FocusSession, uid: String): Map<String, Any> = mapOf(
        "id" to s.id,
        "authorUid" to uid,
        "userHandle" to s.userHandle.take(40),
        "avatarColorHex" to s.avatarColorHex,
        "tag" to s.tag.take(40),
        "tagColorHex" to s.tagColorHex,
        "durationSeconds" to s.durationSeconds.coerceIn(0, 604800),
        "startedAtMillis" to s.startedAtMillis,
        "dateLabel" to s.dateLabel.take(64),
        "stickerStyle" to s.stickerStyle.name,
        "timerOverlayStyle" to s.timerOverlayStyle.name,
        "caption" to s.caption.take(500),
        "kudosUids" to s.kudosUids,
        "comments" to s.comments.map {
            mapOf(
                "id" to it.id,
                "authorUid" to it.authorUid,
                "authorHandle" to it.authorHandle,
                "text" to it.text,
                "timestampLabel" to it.timestampLabel,
            )
        },
    )

    private fun memberToFirestoreMap(m: CompetitorMember): Map<String, Any?> = mapOf(
        "uid" to m.uid,
        "handle" to m.handle.take(40),
        "avatarColorHex" to m.avatarColorHex,
        "dailyHours" to m.dailyHours.map { it.toDouble() },
        "tagBreakdown" to m.tagBreakdown.map {
            mapOf("tag" to it.tag, "hours" to it.hours.toDouble(), "colorHex" to it.colorHex)
        },
        "streakWeeks" to m.streakWeeks.coerceIn(0, 1000),
        "activeToday" to m.activeToday,
        "isLive" to m.isLive,
        "liveTag" to m.liveTag,
        "liveStartedAtMillis" to m.liveStartedAtMillis,
        "nudgedToday" to m.nudgedToday,
    )

    private fun updateAndPersist(transform: (LatentPersistedState) -> LatentPersistedState) {
        val next = transform(_state.value)
        _state.value = next
        val uid = activeUid ?: return
        persistLocalState(uid, next)
        syncWidgetSnapshot()
    }

    private fun syncWidgetSnapshot() {
        val uid = activeUid
        if (uid == null) {
            WidgetSnapshotStore.save(context, WidgetSnapshot(isSignedIn = false))
            LatentWidgetUpdater.refreshAll(context)
            return
        }
        val st = _state.value
        val startOfDay = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val todaySessions = st.sessions.filter { it.startedAtMillis >= startOfDay }
        val todayMinutes = (todaySessions.sumOf { it.durationSeconds } / 60)

        val activeGroup = st.groups.find { it.id == st.activeGroupId } ?: st.groups.firstOrNull()
        val leaderboardTop = activeGroup?.members
            ?.sortedByDescending { it.totalHours }
            ?.take(5)
            ?.map {
                WidgetLeaderRow(
                    handle = it.handle,
                    hours = it.totalHours,
                    isCurrentUser = it.isCurrentUser || it.uid == uid,
                )
            }
            ?: emptyList()

        val latestFeed = _feedSessions.value.firstOrNull { it.visibility != SessionVisibility.PRIVATE }

        WidgetSnapshotStore.save(
            context,
            WidgetSnapshot(
                isSignedIn = true,
                userHandle = st.userHandle,
                todayMinutes = todayMinutes,
                goalMinutes = st.goalMinutes,
                todaySessionsCount = todaySessions.size,
                streakWeeks = st.streakWeeks,
                activeGroupName = activeGroup?.name.orEmpty(),
                leaderboardTop = leaderboardTop,
                latestFeedAuthor = latestFeed?.userHandle.orEmpty(),
                latestFeedTag = latestFeed?.tag.orEmpty(),
                latestFeedDurationMinutes = latestFeed?.let { (it.durationSeconds / 60).coerceAtLeast(1) } ?: 0,
                latestFeedCaption = latestFeed?.caption.orEmpty(),
                latestFeedKudos = latestFeed?.kudosCount ?: 0,
                latestFeedComments = latestFeed?.comments?.size ?: 0,
                latestFeedDateLabel = latestFeed?.dateLabel.orEmpty(),
            ),
        )
        LatentWidgetUpdater.refreshAll(context)
    }

    private fun userStateFile(uid: String): File {
        val dir = File(context.filesDir, "users/$uid").apply { mkdirs() }
        return File(dir, "latent_state_v1.json")
    }

    private fun persistLocalState(uid: String, state: LatentPersistedState) {
        try {
            userStateFile(uid).writeText(json.encodeToString(state))
        } catch (_: Exception) {
        }
    }

    private fun loadLocalUserState(uid: String): LatentPersistedState? {
        val file = userStateFile(uid)
        if (!file.exists()) return null
        return try {
            json.decodeFromString<LatentPersistedState>(file.readText())
        } catch (_: Exception) {
            null
        }
    }

    private fun clearListeners() {
        userDocReg?.remove(); userDocReg = null
        sessionsReg?.remove(); sessionsReg = null
        nudgesReg?.remove(); nudgesReg = null
        groupRegs.values.flatten().forEach { it.remove() }
        groupRegs.clear()
    }

    private fun deriveHandle(user: FirebaseUser): String {
        val emailPrefix = user.email?.substringBefore("@").orEmpty()
        val raw = emailPrefix.ifBlank { user.displayName ?: "user" }
        val clean = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9._]"), "")
        return clean.take(24).ifBlank { "user${user.uid.take(4)}" }
    }
}
