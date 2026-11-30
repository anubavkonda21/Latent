package com.example.latent.data

import android.content.Context
import com.example.latent.camera.TimelapseRenderer
import com.example.latent.model.BlockedAppConfig
import com.example.latent.model.CompetitorMember
import com.example.latent.model.FocusSession
import com.example.latent.model.FocusTag
import com.example.latent.model.FriendLiveStatus
import com.example.latent.model.FriendProfile
import com.example.latent.model.FriendRequest
import com.example.latent.model.LatentPersistedState
import com.example.latent.model.NudgeNotification
import com.example.latent.model.SessionComment
import com.example.latent.model.SessionVisibility
import com.example.latent.model.StickerStyle
import com.example.latent.model.StudyGroup
import com.example.latent.model.TagHourSlice
import com.example.latent.model.TimerOverlayStyle
import com.example.latent.model.UserSearchHit
import com.example.latent.model.defaultBlockedApps
import com.example.latent.model.defaultTags
import com.example.latent.security.LatentSecurity
import com.example.latent.util.Formatters
import com.example.latent.util.ReferralLinks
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
    private var friendsReg: ListenerRegistration? = null
    private var incomingReqReg: ListenerRegistration? = null
    private var sentReqReg: ListenerRegistration? = null
    private val groupRegs = mutableMapOf<String, MutableList<ListenerRegistration>>()
    private val friendDetailRegs = mutableMapOf<String, MutableList<ListenerRegistration>>()
    private val feedByGroup = mutableMapOf<String, List<FocusSession>>()
    private val feedByFriend = mutableMapOf<String, List<FocusSession>>()
    private val pendingDeleteIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val pendingUploadIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    private val backfilledSessionIds = java.util.Collections.synchronizedSet(mutableSetOf<String>())
    @Volatile private var referralGenerationInFlightForUid: String? = null

    private val _state = MutableStateFlow(LatentPersistedState())
    val state: StateFlow<LatentPersistedState> = _state.asStateFlow()

    private val _feedSessions = MutableStateFlow<List<FocusSession>>(emptyList())
    val feedSessions: StateFlow<List<FocusSession>> = _feedSessions.asStateFlow()

    private val _liveFriends = MutableStateFlow<List<FriendLiveStatus>>(emptyList())
    val liveFriends: StateFlow<List<FriendLiveStatus>> = _liveFriends.asStateFlow()

    private val _incomingFriendRequests = MutableStateFlow<List<FriendRequest>>(emptyList())
    val incomingFriendRequests: StateFlow<List<FriendRequest>> = _incomingFriendRequests.asStateFlow()

    private val _sentFriendRequests = MutableStateFlow<List<FriendRequest>>(emptyList())
    val sentFriendRequests: StateFlow<List<FriendRequest>> = _sentFriendRequests.asStateFlow()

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
        feedByFriend.clear()
        pendingDeleteIds.clear()
        pendingUploadIds.clear()
        backfilledSessionIds.clear()
        referralGenerationInFlightForUid = null
        _feedSessions.value = emptyList()
        _liveFriends.value = emptyList()
        _incomingFriendRequests.value = emptyList()
        _sentFriendRequests.value = emptyList()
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
        val rawEmail = user.email.orEmpty()
        val email = if (LatentSecurity.isHandleAuthEmail(rawEmail)) "" else rawEmail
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
        val directFriends = _state.value.friends
        val now = System.currentTimeMillis()
        val liveFromFriends = directFriends
            .filter { it.isLive && it.liveStartedAtMillis != null }
            .map { f ->
                val elapsed = ((now - (f.liveStartedAtMillis ?: now)) / 1000L).toInt().coerceAtLeast(0)
                FriendLiveStatus(
                    uid = f.uid,
                    handle = f.handle,
                    avatarColorHex = f.avatarColorHex,
                    tag = f.liveTag ?: "Focus",
                    elapsedSeconds = elapsed,
                    isCameraOn = true,
                )
            }
        val liveFromGroups = groups
            .flatMap { it.members }
            .filter { !it.isCurrentUser && it.isLive && it.liveStartedAtMillis != null }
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
        _liveFriends.value = (liveFromFriends + liveFromGroups).distinctBy { it.uid }
    }

    fun setLiveRecordingStatus(isLive: Boolean, tag: String?, startedAtMillis: Long?) {
        val uid = activeUid ?: return
        val st = _state.value
        val groupIds = st.groupIds
        groupIds.forEach { gid ->
            db.collection("groups").document(gid)
                .collection("members").document(uid)
                .set(
                    mapOf(
                        "uid" to uid,
                        "handle" to st.userHandle,
                        "isLive" to isLive,
                        "liveTag" to tag,
                        "liveStartedAtMillis" to startedAtMillis,
                    ),
                    SetOptions.merge(),
                )
        }
        db.collection("users").document(uid)
            .collection("presence").document("status")
            .set(
                mapOf(
                    "uid" to uid,
                    "handle" to st.userHandle.take(40).ifBlank { "user" },
                    "avatarColorHex" to st.userAvatarColorHex,
                    "isLive" to isLive,
                    "liveTag" to tag,
                    "liveStartedAtMillis" to startedAtMillis,
                    "streakWeeks" to st.streakWeeks.coerceIn(0, 1000),
                    "updatedAtMillis" to System.currentTimeMillis(),
                ),
                SetOptions.merge(),
            )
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
        val activeGroupId = current.activeGroupId.takeIf { it.isNotBlank() } ?: current.groupIds.firstOrNull()
        // If user has Friends connected and no Study Groups, auto-include Friends rather than dropping group share
        val resolvedVisibility = if (visibility == SessionVisibility.GROUP && current.groupIds.isEmpty() && current.friends.isNotEmpty()) {
            SessionVisibility.FRIENDS
        } else {
            visibility
        }
        val shareFriends = resolvedVisibility == SessionVisibility.FRIENDS
        val targetGroupIds = if (resolvedVisibility == SessionVisibility.GROUP && activeGroupId != null) {
            listOf(activeGroupId)
        } else {
            emptyList()
        }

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
            visibility = resolvedVisibility,
            isCameraOn = isCameraOn,
            framePaths = framePaths,
            syntheticSceneSeed = (startedAtMillis % 6).toInt(),
            caption = caption,
            groupId = targetGroupIds.firstOrNull(),
            sharedWithFriends = shareFriends,
            sharedGroupIds = targetGroupIds,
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
                    val encodedFrames = if (session.isCameraOn && (session.sharesWithFriends() || session.effectiveGroupIds().isNotEmpty())) {
                        TimelapseRenderer.encodeSharedFrames(session)
                    } else {
                        emptyList()
                    }
                    val uploadSession = if (encodedFrames.isNotEmpty()) {
                        updateAndPersist { st ->
                            st.copy(
                                sessions = st.sessions.map {
                                    if (it.id == session.id) it.copy(sharedFrames = encodedFrames) else it
                                }
                            )
                        }
                        session.copy(sharedFrames = encodedFrames)
                    } else {
                        session
                    }
                    db.collection("users").document(uid)
                        .collection("sessions").document(session.id)
                        .set(sessionToFirestoreMap(uploadSession, uid))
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
                    syncPublishedDestinationsToCloud(
                        session = uploadSession,
                        uid = uid,
                        previousGroupIds = emptyList(),
                    )
                    if (uploadSession.visibility == SessionVisibility.PRIVATE && !uploadSession.sharesWithFriends() && uploadSession.effectiveGroupIds().isEmpty()) {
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
        sharedWithFriends: Boolean = (visibility == SessionVisibility.FRIENDS),
        sharedGroupIds: List<String> = emptyList(),
        caption: String,
        lockAfterSave: Boolean = false,
    ) {
        val previous = _state.value.sessions.find { it.id == sessionId }
        if (previous?.isEditLocked == true) return
        val existingFeed = _feedSessions.value.find { it.id == sessionId }
        val prevGroupIds = previous?.effectiveGroupIds().orEmpty()

        var resolvedTargetGroupIds = emptyList<String>()
        updateAndPersist { st ->
            val fallbackGid = st.activeGroupId.takeIf { it.isNotBlank() } ?: st.groupIds.firstOrNull()
            resolvedTargetGroupIds = if (visibility == SessionVisibility.GROUP || sharedGroupIds.isNotEmpty()) {
                sharedGroupIds.ifEmpty { listOfNotNull(previous?.groupId ?: fallbackGid) }.distinct()
            } else {
                emptyList()
            }
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) {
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
                            groupId = resolvedTargetGroupIds.firstOrNull(),
                            sharedWithFriends = sharedWithFriends,
                            sharedGroupIds = resolvedTargetGroupIds,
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
        (prevGroupIds - resolvedTargetGroupIds.toSet()).forEach { removedGid ->
            feedByGroup[removedGid] = feedByGroup[removedGid]?.filterNot { it.id == sessionId } ?: emptyList()
        }
        if (updated != null) {
            resolvedTargetGroupIds.forEach { gid ->
                val currentList = feedByGroup[gid].orEmpty()
                if (currentList.any { it.id == sessionId }) {
                    feedByGroup[gid] = currentList.map { f ->
                        if (f.id == sessionId) updated.copy(groupId = gid) else f
                    }
                }
            }
            val uid = activeUid
            if (uid != null && !sharedWithFriends) {
                feedByFriend[uid] = feedByFriend[uid]?.filterNot { it.id == sessionId } ?: emptyList()
            }
        }
        rebuildCombinedFeed()

        val uid = activeUid ?: return
        val finalUpdated = updated ?: return
        scope.launch {
            try {
                val encodedFrames = if (finalUpdated.isCameraOn && (finalUpdated.sharesWithFriends() || finalUpdated.effectiveGroupIds().isNotEmpty())) {
                    TimelapseRenderer.encodeSharedFrames(finalUpdated)
                } else {
                    emptyList()
                }
                val withFrames = if (encodedFrames.isNotEmpty()) {
                    updateAndPersist { st ->
                        st.copy(
                            sessions = st.sessions.map {
                                if (it.id == sessionId) it.copy(sharedFrames = encodedFrames) else it
                            }
                        )
                    }
                    finalUpdated.copy(sharedFrames = encodedFrames)
                } else {
                    finalUpdated
                }

                db.collection("users").document(uid)
                    .collection("sessions").document(sessionId)
                    .set(sessionToFirestoreMap(withFrames, uid), SetOptions.merge())

                syncPublishedDestinationsToCloud(
                    session = withFrames,
                    uid = uid,
                    previousGroupIds = prevGroupIds,
                )
                rebuildCombinedFeed()
            } catch (_: Exception) {
            }
        }
    }

    private suspend fun syncPublishedDestinationsToCloud(
        session: FocusSession,
        uid: String,
        previousGroupIds: List<String>,
    ) {
        val targetGroupIds = session.effectiveGroupIds()
        (previousGroupIds - targetGroupIds.toSet()).forEach { removedGid ->
            runCatching {
                db.collection("groups").document(removedGid)
                    .collection("feed").document(session.id)
                    .delete()
                    .await()
            }
        }
        targetGroupIds.forEach { gid ->
            upsertFeedDoc(
                feedRef = db.collection("groups").document(gid).collection("feed").document(session.id),
                session = session,
                uid = uid,
            )
        }

        val friendFeedRef = db.collection("users").document(uid)
            .collection("friend_feed").document(session.id)
        if (session.sharesWithFriends()) {
            upsertFeedDoc(feedRef = friendFeedRef, session = session, uid = uid)
        } else {
            runCatching { friendFeedRef.delete().await() }
        }
    }

    private suspend fun upsertFeedDoc(
        feedRef: com.google.firebase.firestore.DocumentReference,
        session: FocusSession,
        uid: String,
    ) {
        val existingSnap = runCatching { feedRef.get().await() }.getOrNull()
        if (existingSnap != null && existingSnap.exists()) {
            // Update visual/caption fields only so kudosUids & comments are preserved
            val updateMap = mutableMapOf<String, Any>(
                "userHandle" to session.userHandle.take(40),
                "avatarColorHex" to session.avatarColorHex,
                "tag" to session.tag.take(40),
                "tagColorHex" to session.tagColorHex,
                "stickerStyle" to session.stickerStyle.name,
                "timerOverlayStyle" to session.timerOverlayStyle.name,
                "caption" to session.caption.take(500),
            )
            if (session.sharedFrames.isNotEmpty()) {
                updateMap["sharedFrames"] = session.sharedFrames.take(16)
            }
            runCatching {
                feedRef.update(updateMap).await()
            }
        } else {
            runCatching {
                feedRef.set(sessionToGroupFeedMap(session, uid)).await()
            }
        }
    }

    /** Delete a session owned by the current user from local state, Firestore user doc, and all feeds. */
    fun deleteSession(session: FocusSession) {
        val uid = activeUid ?: return
        pendingDeleteIds.add(session.id)
        pendingUploadIds.remove(session.id)

        // 1. Remove from local state & cached group/friend feeds immediately
        feedByGroup.forEach { (gid, list) ->
            feedByGroup[gid] = list.filterNot { it.id == session.id }
        }
        feedByFriend[uid] = feedByFriend[uid]?.filterNot { it.id == session.id } ?: emptyList()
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
                db.collection("users").document(uid)
                    .collection("sessions").document(session.id)
                    .delete()
                    .await()

                db.collection("users").document(uid)
                    .update(
                        mapOf(
                            "streakWeeks" to _state.value.streakWeeks,
                            "updatedAtMillis" to System.currentTimeMillis(),
                        )
                    )

                session.effectiveGroupIds().forEach { gid ->
                    runCatching {
                        db.collection("groups").document(gid)
                            .collection("feed").document(session.id)
                            .delete()
                            .await()
                    }
                }
                runCatching {
                    db.collection("users").document(uid)
                        .collection("friend_feed").document(session.id)
                        .delete()
                        .await()
                }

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
        val fresh = _feedSessions.value.find { it.id == session.id }
            ?: _state.value.sessions.find { it.id == session.id }
            ?: session
        val currentlyLiked = fresh.kudosUids.contains(uid) || fresh.hasUserKudos
        val nextUids = if (currentlyLiked) fresh.kudosUids - uid else (fresh.kudosUids + uid).distinct()
        val kudosOp = if (currentlyLiked) FieldValue.arrayRemove(uid) else FieldValue.arrayUnion(uid)

        applyReactionUpdate(
            fresh = fresh,
            uid = uid,
            field = "kudosUids",
            fieldOp = kudosOp,
        ) { s ->
            s.copy(
                kudosUids = nextUids,
                hasUserKudos = !currentlyLiked,
                kudosCount = nextUids.size,
            )
        }
    }

    fun addComment(session: FocusSession, text: String) {
        val uid = activeUid ?: return
        val trimmed = text.trim().take(280)
        if (trimmed.isEmpty()) return
        val fresh = _feedSessions.value.find { it.id == session.id }
            ?: _state.value.sessions.find { it.id == session.id }
            ?: session
        val comment = SessionComment(
            id = UUID.randomUUID().toString().take(8),
            authorUid = uid,
            authorHandle = _state.value.userHandle,
            text = trimmed,
            timestampLabel = "just now",
        )
        val nextComments = fresh.comments + comment
        val commentOp = FieldValue.arrayUnion(
            mapOf(
                "id" to comment.id,
                "authorUid" to comment.authorUid,
                "authorHandle" to comment.authorHandle,
                "text" to comment.text,
                "timestampLabel" to comment.timestampLabel,
            )
        )

        applyReactionUpdate(
            fresh = fresh,
            uid = uid,
            field = "comments",
            fieldOp = commentOp,
        ) { s ->
            s.copy(comments = nextComments)
        }
    }

    private fun applyReactionUpdate(
        fresh: FocusSession,
        uid: String,
        field: String,
        fieldOp: FieldValue,
        mutate: (FocusSession) -> FocusSession,
    ) {
        val targetGroupIds = fresh.effectiveGroupIds()
            .ifEmpty {
                if (fresh.visibility == SessionVisibility.GROUP) {
                    listOfNotNull(_state.value.activeGroupId.takeIf { it.isNotBlank() } ?: _state.value.groupIds.firstOrNull())
                } else {
                    emptyList()
                }
            }

        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == fresh.id) {
                        mutate(s).copy(
                            groupId = s.groupId ?: targetGroupIds.firstOrNull(),
                            sharedGroupIds = (s.sharedGroupIds + targetGroupIds).distinct(),
                        )
                    } else s
                }
            )
        }
        targetGroupIds.forEach { gid ->
            feedByGroup[gid] = feedByGroup[gid].orEmpty().map { f ->
                if (f.id == fresh.id) mutate(f) else f
            }
        }
        if (fresh.sharesWithFriends() && fresh.userUid.isNotBlank()) {
            feedByFriend[fresh.userUid] = feedByFriend[fresh.userUid].orEmpty().map { f ->
                if (f.id == fresh.id) mutate(f) else f
            }
        }
        rebuildCombinedFeed()

        val updatedSession = _state.value.sessions.find { it.id == fresh.id }
            ?: mutate(fresh).copy(
                groupId = targetGroupIds.firstOrNull(),
                sharedGroupIds = targetGroupIds,
            )
        val isOwner = fresh.userUid == uid || fresh.userUid.isBlank()

        scope.launch {
            if (isOwner) {
                runCatching {
                    db.collection("users").document(uid)
                        .collection("sessions").document(fresh.id)
                        .update(field, fieldOp)
                        .await()
                }.onFailure {
                    runCatching {
                        db.collection("users").document(uid)
                            .collection("sessions").document(fresh.id)
                            .set(sessionToFirestoreMap(updatedSession, uid), SetOptions.merge())
                            .await()
                    }
                }
            }
            targetGroupIds.forEach { gid ->
                val feedRef = db.collection("groups").document(gid).collection("feed").document(fresh.id)
                val res = runCatching { feedRef.update(field, fieldOp).await() }
                if (res.isFailure && isOwner) {
                    runCatching { feedRef.set(sessionToGroupFeedMap(updatedSession, uid)).await() }
                }
            }
            if (fresh.sharesWithFriends() && fresh.userUid.isNotBlank()) {
                val friendFeedRef = db.collection("users").document(fresh.userUid)
                    .collection("friend_feed").document(fresh.id)
                val res = runCatching { friendFeedRef.update(field, fieldOp).await() }
                if (res.isFailure && isOwner) {
                    runCatching { friendFeedRef.set(sessionToGroupFeedMap(updatedSession, uid)).await() }
                }
            }
        }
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

    /** Atomically reserve a handle on a first-come, first-served basis during onboarding. */
    suspend fun claimUniqueHandle(rawHandle: String): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        if (_state.value.onboardingCompleted) {
            return Result.failure(IllegalStateException("Handle is permanent and cannot be changed after setup."))
        }
        val clean = normalizeHandle(rawHandle)
        if (clean.length < 3) {
            return Result.failure(IllegalArgumentException("Handle must be at least 3 characters (letters, numbers, . or _)."))
        }

        return runCatching {
            db.runTransaction { tx ->
                val newRef = db.collection("handles").document(clean)
                val newSnap = tx.get(newRef)
                if (newSnap.exists() && newSnap.getString("ownerUid") != uid) {
                    throw IllegalStateException("@$clean is already taken. Try another or generate one.")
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
            }.await()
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
        val claimedReferral = generateAndClaimUniqueReferralCode(
            uid = uid,
            handle = claimedHandle,
            avatarColorHex = _state.value.userAvatarColorHex,
        ).getOrElse { _state.value.referralCode }
        val now = System.currentTimeMillis()

        return runCatching {
            val userPayload = mutableMapOf<String, Any>(
                "uid" to uid,
                "handle" to claimedHandle,
                "fullName" to cleanName,
                "displayName" to cleanName,
                "dateOfBirth" to cleanDob,
                "acceptedTerms" to true,
                "acceptedTermsAtMillis" to now,
                "onboardingCompleted" to true,
                "updatedAtMillis" to now,
            )
            if (claimedReferral.isNotBlank()) {
                userPayload["referralCode"] = claimedReferral
            }
            db.collection("users").document(uid)
                .set(userPayload, SetOptions.merge())
                .await()

            updateAndPersist {
                it.copy(
                    userHandle = claimedHandle,
                    referralCode = claimedReferral.ifBlank { it.referralCode },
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

    /** Generates and atomically claims a unique permanent referral code (`LAT-XXXXXX`) for this user. */
    private suspend fun generateAndClaimUniqueReferralCode(
        uid: String,
        handle: String,
        avatarColorHex: Long,
    ): Result<String> {
        val existing = _state.value.referralCode
        if (ReferralLinks.isValidReferralCode(existing)) {
            return Result.success(existing)
        }
        val cleanHandle = handle.trim().removePrefix("@").ifBlank { "user" }.take(40)
        repeat(10) {
            val candidate = ReferralLinks.generateCandidateCode()
            val claimed = runCatching {
                db.runTransaction { tx ->
                    val ref = db.collection("referrals").document(candidate)
                    val snap = tx.get(ref)
                    if (snap.exists() && snap.getString("ownerUid") != uid) {
                        throw IllegalStateException("collision")
                    }
                    if (!snap.exists()) {
                        tx.set(
                            ref,
                            mapOf(
                                "code" to candidate,
                                "ownerUid" to uid,
                                "ownerHandle" to cleanHandle,
                                "avatarColorHex" to avatarColorHex,
                                "createdAtMillis" to System.currentTimeMillis(),
                            ),
                        )
                    }
                    candidate
                }.await()
            }
            if (claimed.isSuccess) return claimed
        }
        return Result.failure(IllegalStateException("Could not reserve a unique referral code right now."))
    }

    /** Ensures existing users who completed onboarding before referral codes get a unique permanent code. */
    private fun ensureReferralCodeForCurrentUserAsync(
        uid: String,
        handle: String,
        avatarColorHex: Long,
    ) {
        if (referralGenerationInFlightForUid == uid) return
        if (ReferralLinks.isValidReferralCode(_state.value.referralCode)) return
        referralGenerationInFlightForUid = uid
        scope.launch {
            try {
                val res = generateAndClaimUniqueReferralCode(uid, handle, avatarColorHex)
                val code = res.getOrNull() ?: return@launch
                db.collection("users").document(uid)
                    .set(
                        mapOf(
                            "referralCode" to code,
                            "updatedAtMillis" to System.currentTimeMillis(),
                        ),
                        SetOptions.merge(),
                    )
                    .await()
                updateAndPersist { cur ->
                    if (cur.referralCode.isBlank()) cur.copy(referralCode = code) else cur
                }
            } catch (_: Exception) {
            } finally {
                if (referralGenerationInFlightForUid == uid) {
                    referralGenerationInFlightForUid = null
                }
            }
        }
    }

    /** Search app users by `@handle` prefix via the bounded non-PII `/handles` index. */
    suspend fun searchHandlesPrefix(rawQuery: String): List<UserSearchHit> {
        val myUid = activeUid ?: return emptyList()
        val q = normalizeHandle(rawQuery)
        return runCatching {
            val snap = if (q.isBlank()) {
                db.collection("handles")
                    .orderBy("handle")
                    .limit(15)
                    .get()
                    .await()
            } else {
                db.collection("handles")
                    .orderBy("handle")
                    .startAt(q)
                    .endAt(q + "\uf8ff")
                    .limit(15)
                    .get()
                    .await()
            }
            snap.documents.mapNotNull { doc ->
                val ownerUid = doc.getString("ownerUid") ?: return@mapNotNull null
                val handle = doc.getString("handle") ?: doc.id
                if (ownerUid == myUid || handle.isBlank()) return@mapNotNull null
                UserSearchHit(uid = ownerUid, handle = handle)
            }
        }.getOrDefault(emptyList())
    }

    /** Send a two-way friend request (or auto-accept if they already requested you) by code, link, or @handle. */
    suspend fun addFriendByInput(rawInput: String): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        val myState = _state.value
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a referral code, invite link, or @handle."))
        }

        return runCatching {
            val extractedCode = ReferralLinks.extractReferralCode(trimmed)
            var friendUid = ""
            var friendHandle = ""
            var friendColor = 0xFFE8C95F
            var viaCode = ""

            if (extractedCode != null) {
                val snap = db.collection("referrals").document(extractedCode).get().await()
                if (!snap.exists()) {
                    error("No user found with referral code $extractedCode")
                }
                friendUid = snap.getString("ownerUid").orEmpty()
                friendHandle = snap.getString("ownerHandle").orEmpty()
                friendColor = snap.getLong("avatarColorHex") ?: 0xFFE8C95F
                viaCode = extractedCode
            } else {
                val cleanHandle = normalizeHandle(trimmed)
                if (cleanHandle.length < 3) {
                    error("Enter a valid LAT-XXXXXX referral code or @handle.")
                }
                val snap = db.collection("handles").document(cleanHandle).get().await()
                if (!snap.exists()) {
                    error("No user found with handle @$cleanHandle")
                }
                friendUid = snap.getString("ownerUid").orEmpty()
                friendHandle = cleanHandle
            }

            if (friendUid.isBlank() || friendHandle.isBlank()) {
                error("Could not find friend profile.")
            }
            if (friendUid == uid) {
                error("That's your own referral code!")
            }

            val myFriendRef = db.collection("users").document(uid).collection("friends").document(friendUid)
            if (runCatching { myFriendRef.get().await().exists() }.getOrDefault(false)) {
                return@runCatching "Already friends with @$friendHandle"
            }

            val incomingFromTarget = _incomingFriendRequests.value.firstOrNull { it.fromUid == friendUid }
                ?: runCatching {
                    val reqSnap = db.collection("users").document(uid)
                        .collection("friend_requests").document(friendUid).get().await()
                    if (reqSnap.exists()) {
                        FriendRequest(
                            fromUid = reqSnap.getString("fromUid") ?: friendUid,
                            fromHandle = reqSnap.getString("fromHandle") ?: friendHandle,
                            fromAvatarColorHex = reqSnap.getLong("fromAvatarColorHex") ?: friendColor,
                            toUid = reqSnap.getString("toUid") ?: uid,
                            toHandle = reqSnap.getString("toHandle") ?: myState.userHandle,
                            viaCode = reqSnap.getString("viaCode") ?: viaCode,
                            createdAtMillis = reqSnap.getLong("createdAtMillis") ?: 0L,
                        )
                    } else null
                }.getOrNull()

            if (incomingFromTarget != null) {
                return@runCatching acceptFriendRequest(incomingFromTarget).getOrThrow()
            }

            val now = System.currentTimeMillis()
            val myHandle = myState.userHandle.trim().take(40).ifBlank { "user" }
            val targetHandleClean = friendHandle.trim().take(40).ifBlank { "user" }
            val payload = mapOf(
                "fromUid" to uid,
                "fromHandle" to myHandle,
                "fromAvatarColorHex" to myState.userAvatarColorHex,
                "toUid" to friendUid,
                "toHandle" to targetHandleClean,
                "viaCode" to viaCode.take(40),
                "createdAtMillis" to now,
            )

            val incomingRef = db.collection("users").document(friendUid)
                .collection("friend_requests").document(uid)
            val sentRef = db.collection("users").document(uid)
                .collection("sent_requests").document(friendUid)

            val alreadyPending = runCatching { incomingRef.get().await().exists() }.getOrDefault(false)
            if (!alreadyPending) {
                incomingRef.set(payload).await()
            }
            val sentExists = runCatching { sentRef.get().await().exists() }.getOrDefault(false)
            if (!sentExists) {
                sentRef.set(payload).await()
            }

            val outgoingReq = FriendRequest(
                fromUid = uid,
                fromHandle = myHandle,
                fromAvatarColorHex = myState.userAvatarColorHex,
                toUid = friendUid,
                toHandle = targetHandleClean,
                viaCode = viaCode.take(40),
                createdAtMillis = now,
            )
            _sentFriendRequests.value = (listOf(outgoingReq) + _sentFriendRequests.value.filterNot { it.toUid == friendUid })
            showTransientBanner(targetHandleClean, "Friend request sent to @$targetHandleClean")
            "Friend request sent to @$targetHandleClean"
        }
    }

    /** Accept an incoming two-way friend request, creating mutual friend links before clearing the request. */
    suspend fun acceptFriendRequest(req: FriendRequest): Result<String> {
        val uid = activeUid ?: return Result.failure(IllegalStateException("Not signed in"))
        val myState = _state.value
        val fromUid = req.fromUid.trim()
        if (fromUid.isBlank() || fromUid == uid) {
            return Result.failure(IllegalArgumentException("Invalid friend request."))
        }
        return runCatching {
            val now = System.currentTimeMillis()
            val myHandle = myState.userHandle.trim().take(40).ifBlank { "user" }
            val friendHandle = req.fromHandle.trim().take(40).ifBlank { "friend" }
            val viaCode = req.viaCode.take(40)

            val myFriendRef = db.collection("users").document(uid).collection("friends").document(fromUid)
            val theirFriendRef = db.collection("users").document(fromUid).collection("friends").document(uid)

            if (!runCatching { myFriendRef.get().await().exists() }.getOrDefault(false)) {
                myFriendRef.set(
                    mapOf(
                        "friendUid" to fromUid,
                        "handle" to friendHandle,
                        "avatarColorHex" to req.fromAvatarColorHex,
                        "addedByCode" to viaCode,
                        "addedAtMillis" to now,
                    )
                ).await()
            }

            if (!runCatching { theirFriendRef.get().await().exists() }.getOrDefault(false)) {
                theirFriendRef.set(
                    mapOf(
                        "friendUid" to uid,
                        "handle" to myHandle,
                        "avatarColorHex" to myState.userAvatarColorHex,
                        "addedByCode" to viaCode,
                        "addedAtMillis" to now,
                    )
                ).await()
            }

            // Delete request docs only after mutual links exist so rules validating friend_requests succeed.
            runCatching {
                db.collection("users").document(uid).collection("friend_requests").document(fromUid).delete().await()
            }
            runCatching {
                db.collection("users").document(fromUid).collection("sent_requests").document(uid).delete().await()
            }

            _incomingFriendRequests.value = _incomingFriendRequests.value.filterNot { it.fromUid == fromUid }
            val newFriend = FriendProfile(
                uid = fromUid,
                handle = friendHandle,
                avatarColorHex = req.fromAvatarColorHex,
                addedByCode = viaCode,
                addedAtMillis = now,
            )
            updateAndPersist { cur ->
                val without = cur.friends.filterNot { it.uid == fromUid }
                cur.copy(friends = listOf(newFriend) + without)
            }
            ensureFriendDetailListeners((_state.value.friends.map { it.uid } + fromUid).distinct())
            backfilledSessionIds.clear()
            scope.launch { backfillPublishedSessionsToCloud(uid, _state.value.sessions, forceFriendBackfill = true) }
            showTransientBanner(friendHandle, "You and @$friendHandle are now friends!")
            "You and @$friendHandle are now friends!"
        }
    }

    fun declineFriendRequest(req: FriendRequest) {
        val uid = activeUid ?: return
        _incomingFriendRequests.value = _incomingFriendRequests.value.filterNot { it.fromUid == req.fromUid }
        scope.launch {
            runCatching {
                db.collection("users").document(uid).collection("friend_requests").document(req.fromUid).delete().await()
            }
            runCatching {
                db.collection("users").document(req.fromUid).collection("sent_requests").document(uid).delete().await()
            }
        }
    }

    fun cancelSentFriendRequest(req: FriendRequest) {
        val uid = activeUid ?: return
        _sentFriendRequests.value = _sentFriendRequests.value.filterNot { it.toUid == req.toUid }
        scope.launch {
            runCatching {
                db.collection("users").document(req.toUid).collection("friend_requests").document(uid).delete().await()
            }
            runCatching {
                db.collection("users").document(uid).collection("sent_requests").document(req.toUid).delete().await()
            }
        }
    }

    fun removeFriend(friendUid: String) {
        val uid = activeUid ?: return
        friendDetailRegs.remove(friendUid)?.forEach { it.remove() }
        feedByFriend.remove(friendUid)
        updateAndPersist { st ->
            st.copy(friends = st.friends.filterNot { it.uid == friendUid })
        }
        tickLiveFriends()
        rebuildCombinedFeed()

        scope.launch {
            runCatching {
                db.collection("users").document(uid).collection("friends").document(friendUid).delete().await()
            }
            runCatching {
                db.collection("users").document(friendUid).collection("friends").document(uid).delete().await()
            }
            runCatching {
                db.collection("users").document(uid).collection("friend_requests").document(friendUid).delete().await()
            }
            runCatching {
                db.collection("users").document(friendUid).collection("sent_requests").document(uid).delete().await()
            }
        }
    }

    private suspend fun backfillPublishedSessionsToCloud(
        uid: String,
        sessions: List<FocusSession>,
        forceFriendBackfill: Boolean = false,
    ) {
        val hasFriends = _state.value.friends.isNotEmpty()
        sessions.forEach { s ->
            if (pendingDeleteIds.contains(s.id)) return@forEach
            val promoteUngrouped = s.visibility == SessionVisibility.GROUP &&
                s.effectiveGroupIds().isEmpty() &&
                hasFriends
            val shouldShareFriends = s.sharesWithFriends() || promoteUngrouped
            val hasGroups = s.effectiveGroupIds().isNotEmpty()
            if (!shouldShareFriends && !hasGroups) return@forEach
            if (!forceFriendBackfill && backfilledSessionIds.contains(s.id)) return@forEach
            backfilledSessionIds.add(s.id)

            try {
                val encodedFrames = if (s.sharedFrames.isEmpty() && s.isCameraOn && s.framePaths.isNotEmpty()) {
                    TimelapseRenderer.encodeSharedFrames(s)
                } else {
                    s.sharedFrames
                }
                val resolved = s.copy(
                    visibility = if (promoteUngrouped) SessionVisibility.FRIENDS else s.visibility,
                    sharedWithFriends = shouldShareFriends,
                    sharedFrames = encodedFrames,
                )
                if (promoteUngrouped || encodedFrames.size != s.sharedFrames.size) {
                    updateAndPersist { st ->
                        st.copy(
                            sessions = st.sessions.map { cur ->
                                if (cur.id == s.id) {
                                    cur.copy(
                                        visibility = resolved.visibility,
                                        sharedWithFriends = resolved.sharedWithFriends,
                                        sharedFrames = resolved.sharedFrames,
                                    )
                                } else cur
                            }
                        )
                    }
                    db.collection("users").document(uid)
                        .collection("sessions").document(s.id)
                        .set(sessionToFirestoreMap(resolved, uid), SetOptions.merge())
                        .await()
                }
                syncPublishedDestinationsToCloud(
                    session = resolved,
                    uid = uid,
                    previousGroupIds = emptyList(),
                )
            } catch (_: Exception) {
            }
        }
        rebuildCombinedFeed()
    }

    fun nudgeFriend(friend: FriendProfile) {
        val uid = activeUid ?: return
        val myHandle = _state.value.userHandle
        showTransientBanner(myHandle, "You nudged @${friend.handle} to lock in")
        if (friend.uid.isNotBlank() && friend.uid != uid) {
            val nudgeId = UUID.randomUUID().toString().take(12)
            db.collection("users").document(friend.uid)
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
        }
    }

    fun updateSettings(
        goalMinutes: Int? = null,
        pomodoroFocusMinutes: Int? = null,
        pomodoroBreakMinutes: Int? = null,
        autoDimEnabled: Boolean? = null,
        pauseOnAppSwitch: Boolean? = null,
        appBlockerEnabled: Boolean? = null,
    ) {
        updateAndPersist { st ->
            st.copy(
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
                val referralCode = snap.getString("referralCode").orEmpty()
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
                        referralCode = referralCode.ifBlank { st.referralCode },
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
                if ((onboardingDone == true || _state.value.onboardingCompleted) && referralCode.isBlank()) {
                    ensureReferralCodeForCurrentUserAsync(
                        uid = uid,
                        handle = handle ?: _state.value.userHandle,
                        avatarColorHex = _state.value.userAvatarColorHex,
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
                    val feedOverride = feedByGroup.values.flatten().find { it.id == id }
                        ?: feedByFriend[uid]?.find { it.id == id }
                    val vis = doc.getString("visibility")
                        ?.let { runCatching { SessionVisibility.valueOf(it) }.getOrNull() }
                        ?: SessionVisibility.GROUP
                    val stkr = doc.getString("stickerStyle")
                        ?.let { runCatching { StickerStyle.valueOf(it) }.getOrNull() }
                        ?: StickerStyle.CLASSIC
                    val tmr = doc.getString("timerOverlayStyle")
                        ?.let { runCatching { TimerOverlayStyle.valueOf(it) }.getOrNull() }
                        ?: TimerOverlayStyle.NONE
                    val docKudosUids = (doc.get("kudosUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    val docComments = parseCommentsList(doc.get("comments"))
                    val resolvedKudosUids = when {
                        feedOverride != null -> feedOverride.kudosUids
                        docKudosUids.isNotEmpty() -> docKudosUids
                        existing != null && pendingUploadIds.contains(id) -> existing.kudosUids
                        else -> docKudosUids
                    }
                    val resolvedComments = when {
                        feedOverride != null -> feedOverride.comments
                        docComments.isNotEmpty() -> docComments
                        existing != null && pendingUploadIds.contains(id) -> existing.comments
                        else -> docComments
                    }
                    val resolvedGroupId = doc.getString("groupId") ?: feedOverride?.groupId ?: existing?.groupId
                    val docGroupIds = (doc.get("sharedGroupIds") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    val docSharedFriends = doc.getBoolean("sharedWithFriends") ?: (vis == SessionVisibility.FRIENDS)
                    val docSharedFrames = (doc.get("sharedFrames") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
                    val resolvedSharedFrames = when {
                        docSharedFrames.isNotEmpty() -> docSharedFrames
                        feedOverride != null && feedOverride.sharedFrames.isNotEmpty() -> feedOverride.sharedFrames
                        else -> existing?.sharedFrames ?: emptyList()
                    }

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
                        sharedFrames = resolvedSharedFrames,
                        syntheticSceneSeed = (doc.getLong("syntheticSceneSeed") ?: 0L).toInt(),
                        stickerStyle = stkr,
                        timerOverlayStyle = tmr,
                        trimStartFrac = (doc.getDouble("trimStartFrac") ?: 0.0).toFloat(),
                        trimEndFrac = (doc.getDouble("trimEndFrac") ?: 1.0).toFloat(),
                        playbackSpeed = (doc.getDouble("playbackSpeed") ?: 1.0).toFloat(),
                        kudosUids = resolvedKudosUids,
                        kudosCount = resolvedKudosUids.size,
                        hasUserKudos = resolvedKudosUids.contains(uid),
                        comments = resolvedComments,
                        caption = doc.getString("caption") ?: "",
                        groupId = resolvedGroupId,
                        sharedWithFriends = docSharedFriends,
                        sharedGroupIds = (docGroupIds + listOfNotNull(resolvedGroupId)).distinct(),
                        isEditLocked = doc.getBoolean("isEditLocked")
                            ?: existing?.isEditLocked
                            ?: (vis != SessionVisibility.PRIVATE),
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L,
                    )
                }.filter { !pendingDeleteIds.contains(it.id) }
                    .sortedByDescending { it.startedAtMillis }

                var mergedForBackfill: List<FocusSession> = emptyList()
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
                    mergedForBackfill = merged
                    st.copy(
                        sessions = merged,
                        streakWeeks = computeDailyStreak(merged),
                    )
                }
                rebuildCombinedFeed()
                if (mergedForBackfill.isNotEmpty()) {
                    scope.launch { backfillPublishedSessionsToCloud(uid, mergedForBackfill) }
                }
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

        friendsReg = db.collection("users").document(uid).collection("friends")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                val existingByUid = _state.value.friends.associateBy { it.uid }
                val remoteFriends = snap.documents.mapNotNull { doc ->
                    val fUid = doc.getString("friendUid") ?: doc.id
                    if (fUid.isBlank()) return@mapNotNull null
                    val prev = existingByUid[fUid]
                    FriendProfile(
                        uid = fUid,
                        handle = doc.getString("handle") ?: prev?.handle ?: "friend",
                        avatarColorHex = doc.getLong("avatarColorHex") ?: prev?.avatarColorHex ?: 0xFFE8C95F,
                        addedByCode = doc.getString("addedByCode") ?: prev?.addedByCode.orEmpty(),
                        addedAtMillis = doc.getLong("addedAtMillis") ?: prev?.addedAtMillis ?: 0L,
                        streakWeeks = prev?.streakWeeks ?: 0,
                        isLive = prev?.isLive ?: false,
                        liveTag = prev?.liveTag,
                        liveStartedAtMillis = prev?.liveStartedAtMillis,
                    )
                }.sortedByDescending { it.addedAtMillis }

                val hadFriendsBefore = _state.value.friends.size
                updateAndPersist { st -> st.copy(friends = remoteFriends) }
                ensureFriendDetailListeners(remoteFriends.map { it.uid })
                if (remoteFriends.size > hadFriendsBefore && remoteFriends.isNotEmpty()) {
                    backfilledSessionIds.clear()
                    scope.launch { backfillPublishedSessionsToCloud(uid, _state.value.sessions) }
                }
                tickLiveFriends()
            }
        ensureFriendDetailListeners(_state.value.friends.map { it.uid })

        incomingReqReg = db.collection("users").document(uid).collection("friend_requests")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                _incomingFriendRequests.value = snap.documents.mapNotNull { doc ->
                    val fromUid = doc.getString("fromUid") ?: doc.id
                    if (fromUid.isBlank()) return@mapNotNull null
                    FriendRequest(
                        fromUid = fromUid,
                        fromHandle = doc.getString("fromHandle") ?: "user",
                        fromAvatarColorHex = doc.getLong("fromAvatarColorHex") ?: 0xFFE8C95F,
                        toUid = doc.getString("toUid") ?: uid,
                        toHandle = doc.getString("toHandle") ?: _state.value.userHandle,
                        viaCode = doc.getString("viaCode") ?: "",
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L,
                    )
                }.sortedByDescending { it.createdAtMillis }
            }

        sentReqReg = db.collection("users").document(uid).collection("sent_requests")
            .addSnapshotListener { snap, _ ->
                if (snap == null) return@addSnapshotListener
                _sentFriendRequests.value = snap.documents.mapNotNull { doc ->
                    val toUid = doc.getString("toUid") ?: doc.id
                    if (toUid.isBlank()) return@mapNotNull null
                    FriendRequest(
                        fromUid = doc.getString("fromUid") ?: uid,
                        fromHandle = doc.getString("fromHandle") ?: _state.value.userHandle,
                        fromAvatarColorHex = doc.getLong("fromAvatarColorHex") ?: _state.value.userAvatarColorHex,
                        toUid = toUid,
                        toHandle = doc.getString("toHandle") ?: "user",
                        viaCode = doc.getString("viaCode") ?: "",
                        createdAtMillis = doc.getLong("createdAtMillis") ?: 0L,
                    )
                }.sortedByDescending { it.createdAtMillis }
            }
    }

    private fun parseCommentsList(rawList: Any?): List<SessionComment> =
        (rawList as? List<*>)?.mapNotNull { raw ->
            val m = raw as? Map<*, *> ?: return@mapNotNull null
            SessionComment(
                id = m["id"] as? String ?: "",
                authorUid = m["authorUid"] as? String ?: "",
                authorHandle = m["authorHandle"] as? String ?: "user",
                text = m["text"] as? String ?: "",
                timestampLabel = m["timestampLabel"] as? String ?: "",
            )
        } ?: emptyList()

    private fun commentsToFirestoreList(comments: List<SessionComment>): List<Map<String, Any>> =
        comments.map {
            mapOf(
                "id" to it.id,
                "authorUid" to it.authorUid,
                "authorHandle" to it.authorHandle,
                "text" to it.text,
                "timestampLabel" to it.timestampLabel,
            )
        }

    private fun parseFeedDoc(
        doc: com.google.firebase.firestore.DocumentSnapshot,
        currentUid: String,
        visibility: SessionVisibility,
        groupId: String?,
    ): FocusSession {
        val kudosUids = (doc.get("kudosUids") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val comments = parseCommentsList(doc.get("comments"))
        val sharedFrames = (doc.get("sharedFrames") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()

        return FocusSession(
            id = doc.getString("id") ?: doc.id,
            userUid = doc.getString("authorUid") ?: "",
            userHandle = doc.getString("userHandle") ?: "user",
            avatarColorHex = doc.getLong("avatarColorHex") ?: 0xFFC2A24E,
            tag = doc.getString("tag") ?: "Focus",
            tagColorHex = doc.getLong("tagColorHex") ?: 0xFFC2A24E,
            durationSeconds = (doc.getLong("durationSeconds") ?: 0L).toInt(),
            startedAtMillis = doc.getLong("startedAtMillis") ?: 0L,
            dateLabel = doc.getString("dateLabel") ?: "",
            visibility = visibility,
            sharedFrames = sharedFrames,
            stickerStyle = doc.getString("stickerStyle")
                ?.let { runCatching { StickerStyle.valueOf(it) }.getOrNull() }
                ?: StickerStyle.CLASSIC,
            timerOverlayStyle = doc.getString("timerOverlayStyle")
                ?.let { runCatching { TimerOverlayStyle.valueOf(it) }.getOrNull() }
                ?: TimerOverlayStyle.NONE,
            caption = doc.getString("caption") ?: "",
            kudosUids = kudosUids,
            kudosCount = kudosUids.size,
            hasUserKudos = kudosUids.contains(currentUid),
            comments = comments,
            groupId = groupId,
            isEditLocked = true,
        )
    }

    private fun ensureFriendDetailListeners(friendUids: List<String>) {
        val myUid = activeUid ?: return
        val watchedFeedOwners = (friendUids + myUid).distinct()
        val removed = friendDetailRegs.keys - watchedFeedOwners.toSet()
        removed.forEach { fUid ->
            friendDetailRegs.remove(fUid)?.forEach { it.remove() }
            feedByFriend.remove(fUid)
        }
        watchedFeedOwners.forEach { targetUid ->
            if (friendDetailRegs.containsKey(targetUid)) return@forEach
            val regs = mutableListOf<ListenerRegistration>()

            if (targetUid != myUid) {
                regs += db.collection("users").document(targetUid)
                    .collection("presence").document("status")
                    .addSnapshotListener { snap, _ ->
                        if (snap == null || !snap.exists()) return@addSnapshotListener
                        val isLive = snap.getBoolean("isLive") ?: false
                        val liveTag = snap.getString("liveTag")
                        val liveStarted = snap.getLong("liveStartedAtMillis")
                        val streak = (snap.getLong("streakWeeks") ?: 0L).toInt()
                        val avatarColor = snap.getLong("avatarColorHex")
                        val fHandle = snap.getString("handle")
                        updateAndPersist { st ->
                            st.copy(
                                friends = st.friends.map { f ->
                                    if (f.uid == targetUid) {
                                        f.copy(
                                            handle = fHandle ?: f.handle,
                                            avatarColorHex = avatarColor ?: f.avatarColorHex,
                                            streakWeeks = streak,
                                            isLive = isLive,
                                            liveTag = liveTag,
                                            liveStartedAtMillis = liveStarted,
                                        )
                                    } else f
                                }
                            )
                        }
                        tickLiveFriends()
                    }
            }

            regs += db.collection("users").document(targetUid)
                .collection("friend_feed")
                .addSnapshotListener { snap, _ ->
                    if (snap == null) return@addSnapshotListener
                    val posts = snap.documents.map { doc ->
                        parseFeedDoc(
                            doc = doc,
                            currentUid = myUid,
                            visibility = SessionVisibility.FRIENDS,
                            groupId = null,
                        )
                    }.filterNot { pendingDeleteIds.contains(it.id) }
                    feedByFriend[targetUid] = posts
                    val feedById = posts.associateBy { it.id }
                    if (targetUid == myUid && feedById.isNotEmpty()) {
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
                                        )
                                    } else s
                                }
                            )
                        }
                    }
                    rebuildCombinedFeed()
                }

            friendDetailRegs[targetUid] = regs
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
                        parseFeedDoc(
                            doc = doc,
                            currentUid = uid,
                            visibility = SessionVisibility.GROUP,
                            groupId = gid,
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
        val localShared = _state.value.sessions.filter {
            it.visibility != SessionVisibility.PRIVATE || it.sharesWithFriends() || it.sharesWithGroups()
        }
        val groupPosts = feedByGroup.values.flatten()
        val friendPosts = feedByFriend.values.flatten()
        val mergedById = linkedMapOf<String, FocusSession>()
        val localById = localShared.associateBy { it.id }

        fun mergePost(incoming: FocusSession, fromFriends: Boolean, fromGroup: String?) {
            val existing = mergedById[incoming.id]
            val local = localById[incoming.id]
            val mergedGroupIds = ((existing?.sharedGroupIds.orEmpty()) +
                listOfNotNull(fromGroup, existing?.groupId, local?.groupId) +
                (local?.sharedGroupIds.orEmpty())).distinct()
            val mergedFriends = fromFriends ||
                (existing?.sharedWithFriends == true) ||
                (local?.sharesWithFriends() == true)
            val base = existing ?: incoming
            val bestKudos = if (incoming.kudosUids.size >= base.kudosUids.size) incoming.kudosUids else base.kudosUids
            val bestComments = if (incoming.comments.size >= base.comments.size) incoming.comments else base.comments
            val resolvedSharedFrames = when {
                incoming.sharedFrames.isNotEmpty() -> incoming.sharedFrames
                local != null && local.sharedFrames.isNotEmpty() -> local.sharedFrames
                else -> base.sharedFrames
            }
            mergedById[incoming.id] = base.copy(
                groupId = mergedGroupIds.firstOrNull(),
                sharedGroupIds = mergedGroupIds,
                sharedWithFriends = mergedFriends,
                kudosUids = bestKudos,
                kudosCount = bestKudos.size,
                hasUserKudos = activeUid?.let { bestKudos.contains(it) } ?: base.hasUserKudos,
                comments = bestComments,
                framePaths = local?.framePaths ?: base.framePaths,
                sharedFrames = resolvedSharedFrames,
                trimStartFrac = local?.trimStartFrac ?: base.trimStartFrac,
                trimEndFrac = local?.trimEndFrac ?: base.trimEndFrac,
                playbackSpeed = local?.playbackSpeed ?: base.playbackSpeed,
                isCameraOn = local?.isCameraOn ?: base.isCameraOn,
                syntheticSceneSeed = local?.syntheticSceneSeed ?: base.syntheticSceneSeed,
            )
        }

        groupPosts.forEach { g -> mergePost(g, fromFriends = false, fromGroup = g.groupId) }
        friendPosts.forEach { f -> mergePost(f, fromFriends = true, fromGroup = null) }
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
                val referralCode = snap.getString("referralCode").orEmpty()
                updateAndPersist { st ->
                    st.copy(
                        userHandle = handle ?: st.userHandle,
                        referralCode = referralCode.ifBlank { st.referralCode },
                        fullName = if (fullName.isNotBlank()) fullName else st.fullName,
                        dateOfBirth = if (dob.isNotBlank()) dob else st.dateOfBirth,
                        acceptedTerms = accepted || st.acceptedTerms,
                        acceptedTermsAtMillis = if (acceptedAt > 0L) acceptedAt else st.acceptedTermsAtMillis,
                        onboardingCompleted = onboardingDone || st.onboardingCompleted,
                    )
                }
                if (onboardingDone && referralCode.isBlank()) {
                    ensureReferralCodeForCurrentUserAsync(
                        uid = user.uid,
                        handle = handle ?: _state.value.userHandle,
                        avatarColorHex = _state.value.userAvatarColorHex,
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

    private fun userStateToFirestoreMap(st: LatentPersistedState): Map<String, Any?> {
        val map = mutableMapOf<String, Any?>(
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
        if (ReferralLinks.isValidReferralCode(st.referralCode)) {
            map["referralCode"] = st.referralCode
        }
        return map
    }

    private fun sessionToFirestoreMap(s: FocusSession, uid: String): Map<String, Any?> = mapOf(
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
        "groupId" to s.groupId,
        "sharedWithFriends" to s.sharedWithFriends,
        "sharedGroupIds" to s.sharedGroupIds.take(50),
        "isEditLocked" to s.isEditLocked,
        "sharedFrames" to s.sharedFrames.take(16),
        "kudosUids" to s.kudosUids.take(200),
        "comments" to commentsToFirestoreList(s.comments.take(200)),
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
        "sharedFrames" to s.sharedFrames.take(16),
        "kudosUids" to s.kudosUids.take(200),
        "comments" to commentsToFirestoreList(s.comments.take(200)),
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

    private fun encryptedUserStateFile(uid: String): File {
        val dir = File(context.filesDir, "users/$uid").apply { mkdirs() }
        return File(dir, "latent_state_v1.enc")
    }

    private fun legacyPlaintextUserStateFile(uid: String): File {
        val dir = File(context.filesDir, "users/$uid")
        return File(dir, "latent_state_v1.json")
    }

    private fun persistLocalState(uid: String, state: LatentPersistedState) {
        try {
            val encoded = json.encodeToString(state)
            LatentSecurity.writeEncryptedText(encryptedUserStateFile(uid), encoded)
            val legacy = legacyPlaintextUserStateFile(uid)
            if (legacy.exists()) runCatching { legacy.delete() }
        } catch (_: Exception) {
        }
    }

    private fun loadLocalUserState(uid: String): LatentPersistedState? {
        val encFile = encryptedUserStateFile(uid)
        val decrypted = runCatching { LatentSecurity.readEncryptedText(encFile) }.getOrNull()
        if (!decrypted.isNullOrBlank()) {
            return try {
                json.decodeFromString<LatentPersistedState>(decrypted)
            } catch (_: Exception) {
                null
            }
        }
        // Seamless one-time migration from legacy plaintext JSON into hardware-backed AES-256-GCM vault
        val legacyFile = legacyPlaintextUserStateFile(uid)
        if (!legacyFile.exists()) return null
        return try {
            val loaded = json.decodeFromString<LatentPersistedState>(legacyFile.readText())
            persistLocalState(uid, loaded)
            runCatching { legacyFile.delete() }
            loaded
        } catch (_: Exception) {
            null
        }
    }

    private fun clearListeners() {
        userDocReg?.remove(); userDocReg = null
        sessionsReg?.remove(); sessionsReg = null
        nudgesReg?.remove(); nudgesReg = null
        friendsReg?.remove(); friendsReg = null
        incomingReqReg?.remove(); incomingReqReg = null
        sentReqReg?.remove(); sentReqReg = null
        _incomingFriendRequests.value = emptyList()
        _sentFriendRequests.value = emptyList()
        groupRegs.values.flatten().forEach { it.remove() }
        groupRegs.clear()
        friendDetailRegs.values.flatten().forEach { it.remove() }
        friendDetailRegs.clear()
    }

    private fun deriveHandle(user: FirebaseUser): String {
        val emailPrefix = user.email?.substringBefore("@").orEmpty()
        val raw = emailPrefix.ifBlank { user.displayName ?: "user" }
        val clean = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9._]"), "")
        return clean.take(24).ifBlank { "user${user.uid.take(4)}" }
    }
}
