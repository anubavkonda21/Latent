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
import com.example.latent.util.Formatters
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.util.Calendar
import java.util.UUID

class LatentRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = false
        encodeDefaults = true
    }

    private val stateFile = File(context.filesDir, "latent_state_v1.json")

    private val _state = MutableStateFlow(loadInitialState())
    val state: StateFlow<LatentPersistedState> = _state.asStateFlow()

    private val _liveFriends = MutableStateFlow(seedLiveFriends())
    val liveFriends: StateFlow<List<FriendLiveStatus>> = _liveFriends.asStateFlow()

    private val _activeNudge = MutableStateFlow<NudgeNotification?>(
        NudgeNotification(
            id = "init-nudge",
            senderHandle = "malcolm",
            message = "malcolm nudged you to lock in",
            timeLabel = "now",
        )
    )
    val activeNudge: StateFlow<NudgeNotification?> = _activeNudge.asStateFlow()

    // Base 9-week (63-day) historical effort hours matching trylatent.co heatmap, plus live user sessions on today
    val historicalHeatmapHours: List<Float> = listOf(
        0f, 0f, 1.07f, 5.87f, 0f, 10.11f, 3.91f,
        5.9f, 8.64f, 4.09f, 8.91f, 2.6f, 7.59f, 2.19f,
        7.47f, 9.99f, 3.16f, 3.48f, 5.36f, 0f, 0.41f,
        1.9f, 3.78f, 1.87f, 2.6f, 0f, 2.66f, 0.79f,
        3.92f, 1.97f, 0.46f, 3.0f, 3.45f, 5.51f, 6.23f,
        6.4f, 3.22f, 5.47f, 4.13f, 2.08f, 4.69f, 1.41f,
        6.17f, 7.32f, 5.33f, 1.1f, 6.66f, 3.37f, 3.48f,
        8.91f, 2.08f, 2.27f, 1.06f, 6.29f, 2.08f, 0.68f,
        1.5f, 4.68f, 0.55f, 5.25f, 8.91f, 6.9f, 1.66f,
    )

    fun timelapseDirFor(sessionId: String): File {
        return File(context.filesDir, "timelapses/$sessionId").apply { mkdirs() }
    }

    fun tickLiveFriends() {
        _liveFriends.update { list ->
            list.map { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
        }
    }

    fun dismissNudge() {
        _activeNudge.value = null
    }

    fun triggerIncomingNudge(fromHandle: String) {
        _activeNudge.value = NudgeNotification(
            id = UUID.randomUUID().toString(),
            senderHandle = fromHandle,
            message = "$fromHandle nudged you to lock in",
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
        val id = "usr-${UUID.randomUUID().toString().take(8)}"
        val current = _state.value
        val session = FocusSession(
            id = id,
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
        )

        val addedHours = durationSeconds / 3600f
        val dayIndex = todayWeekDayIndex()

        updateAndPersist { st ->
            val updatedGroups = st.groups.map { group ->
                val hasMe = group.members.any { it.isCurrentUser }
                if (!hasMe) group
                else {
                    val updatedMembers = group.members.map { member ->
                        if (!member.isCurrentUser) member
                        else {
                            val newDays = member.dailyHours.toMutableList()
                            if (dayIndex in newDays.indices) {
                                newDays[dayIndex] = newDays[dayIndex] + addedHours
                            }
                            val existingSlice = member.tagBreakdown.find { it.tag == tag.name }
                            val newSlices = if (existingSlice != null) {
                                member.tagBreakdown.map {
                                    if (it.tag == tag.name) it.copy(hours = it.hours + addedHours) else it
                                }
                            } else {
                                member.tagBreakdown + TagHourSlice(tag.name, addedHours, tag.colorHex)
                            }
                            member.copy(
                                dailyHours = newDays,
                                tagBreakdown = newSlices,
                                activeToday = true,
                            )
                        }
                    }
                    group.copy(members = updatedMembers)
                }
            }
            st.copy(
                sessions = listOf(session) + st.sessions,
                groups = updatedGroups,
            )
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
    ) {
        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) {
                        s.copy(
                            stickerStyle = stickerStyle,
                            timerOverlayStyle = timerOverlayStyle,
                            trimStartFrac = trimStartFrac,
                            trimEndFrac = trimEndFrac,
                            playbackSpeed = playbackSpeed,
                            visibility = visibility,
                            caption = caption,
                        )
                    } else s
                }
            )
        }
    }

    fun toggleKudos(sessionId: String) {
        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) {
                        val nextHas = !s.hasUserKudos
                        val nextCount = if (nextHas) s.kudosCount + 1 else (s.kudosCount - 1).coerceAtLeast(0)
                        s.copy(hasUserKudos = nextHas, kudosCount = nextCount)
                    } else s
                }
            )
        }
    }

    fun addComment(sessionId: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return
        val handle = _state.value.userHandle
        val comment = SessionComment(
            id = UUID.randomUUID().toString().take(8),
            authorHandle = handle,
            text = trimmed,
            timestampLabel = "just now",
        )
        updateAndPersist { st ->
            st.copy(
                sessions = st.sessions.map { s ->
                    if (s.id == sessionId) s.copy(comments = s.comments + comment) else s
                }
            )
        }
    }

    fun nudgeCompetitor(groupId: String, targetHandle: String) {
        updateAndPersist { st ->
            st.copy(
                groups = st.groups.map { g ->
                    if (g.id != groupId) g
                    else g.copy(
                        members = g.members.map { m ->
                            if (m.handle == targetHandle) m.copy(nudgedToday = true) else m
                        }
                    )
                }
            )
        }
        _activeNudge.value = NudgeNotification(
            id = UUID.randomUUID().toString(),
            senderHandle = _state.value.userHandle,
            message = "You nudged @$targetHandle to lock in",
            timeLabel = "now",
        )
    }

    fun selectGroup(groupId: String) {
        updateAndPersist { it.copy(activeGroupId = groupId) }
    }

    fun createStudyGroup(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val st = _state.value
        val code = clean.take(3).uppercase() + "-" + (100..999).random()
        val meMember = st.groups.firstOrNull()?.members?.find { it.isCurrentUser }
            ?: CompetitorMember(
                handle = st.userHandle,
                avatarColorHex = st.userAvatarColorHex,
                dailyHours = listOf(1.2f, 2.0f, 1.8f, 2.5f, 3.0f, 2.1f, 1.4f),
                tagBreakdown = listOf(TagHourSlice("Coding", 9.0f, 0xFFC2A24E), TagHourSlice("Studying", 5.0f, 0xFF85977A)),
                streakWeeks = 4,
                isCurrentUser = true,
            )
        val newGroup = StudyGroup(
            id = "grp-${UUID.randomUUID().toString().take(6)}",
            name = clean,
            dateRangeLabel = "THIS WEEK · CODE $code",
            inviteCode = code,
            members = listOf(
                meMember,
                CompetitorMember(
                    handle = "eddie",
                    avatarColorHex = 0xFFC0705A,
                    dailyHours = listOf(1.1f, 2.4f, 1.5f, 2.2f, 1.8f, 1.0f, 0.8f),
                    tagBreakdown = listOf(TagHourSlice("Building", 8.2f, 0xFF87A75E), TagHourSlice("Coding", 2.6f, 0xFFC2A24E)),
                    streakWeeks = 7,
                ),
                CompetitorMember(
                    handle = "chloe",
                    avatarColorHex = 0xFFA86597,
                    dailyHours = listOf(0.8f, 1.6f, 2.1f, 1.4f, 2.0f, 0.9f, 0f),
                    tagBreakdown = listOf(TagHourSlice("Academics", 5.8f, 0xFFC0705A), TagHourSlice("Other", 3.0f, 0xFF8E7BA6)),
                    streakWeeks = 5,
                    activeToday = false,
                ),
            ),
        )
        updateAndPersist { it.copy(groups = listOf(newGroup) + it.groups, activeGroupId = newGroup.id) }
    }

    fun selectTag(tagName: String) {
        updateAndPersist { it.copy(selectedTagName = tagName) }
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
    }

    fun selectVisibility(visibility: SessionVisibility) {
        updateAndPersist { it.copy(selectedVisibility = visibility) }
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
            val newHandle = userHandle?.trim()?.lowercase()?.replace("@", "")?.ifEmpty { st.userHandle } ?: st.userHandle
            st.copy(
                userHandle = newHandle,
                goalMinutes = goalMinutes ?: st.goalMinutes,
                pomodoroFocusMinutes = pomodoroFocusMinutes ?: st.pomodoroFocusMinutes,
                pomodoroBreakMinutes = pomodoroBreakMinutes ?: st.pomodoroBreakMinutes,
                autoDimEnabled = autoDimEnabled ?: st.autoDimEnabled,
                pauseOnAppSwitch = pauseOnAppSwitch ?: st.pauseOnAppSwitch,
                appBlockerEnabled = appBlockerEnabled ?: st.appBlockerEnabled,
                groups = if (newHandle != st.userHandle) {
                    st.groups.map { g ->
                        g.copy(members = g.members.map { m -> if (m.isCurrentUser) m.copy(handle = newHandle) else m })
                    }
                } else st.groups,
            )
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
    }

    fun todayWeekDayIndex(): Int {
        // 0 = Sun, 1 = Mon ... 6 = Sat
        return (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) - 1).coerceIn(0, 6)
    }

    private fun updateAndPersist(transform: (LatentPersistedState) -> LatentPersistedState) {
        val next = transform(_state.value)
        _state.value = next
        persistState(next)
    }

    private fun persistState(state: LatentPersistedState) {
        try {
            stateFile.writeText(json.encodeToString(state))
        } catch (_: Exception) {
        }
    }

    private fun loadInitialState(): LatentPersistedState {
        if (stateFile.exists()) {
            try {
                val parsed = json.decodeFromString<LatentPersistedState>(stateFile.readText())
                if (parsed.groups.isNotEmpty()) return parsed
            } catch (_: Exception) {
            }
        }
        return seedInitialState().also { persistState(it) }
    }

    private fun seedLiveFriends(): List<FriendLiveStatus> = listOf(
        FriendLiveStatus("rjho", 0xFFC0705A, "Academics", 56 * 60 + 12, isCameraOn = true),
        FriendLiveStatus("krabbykai", 0xFF85977A, "Studying", 1 * 3600 + 32 * 60 + 6, isCameraOn = true),
        FriendLiveStatus("sydney", 0xFFC2A24E, "IMMUN 201", 18 * 60 + 41, isCameraOn = true),
    )

    private fun seedInitialState(): LatentPersistedState {
        val now = System.currentTimeMillis()
        val seededSessions = listOf(
            FocusSession(
                id = "seed-eddie-1",
                userHandle = "eddie",
                avatarColorHex = 0xFFC0705A,
                tag = "Building Latent",
                tagColorHex = 0xFF87A75E,
                durationSeconds = 2 * 3600 + 51 * 60,
                startedAtMillis = now - 2 * 3600_000L,
                dateLabel = "TODAY · 8:42 PM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 0,
                kudosCount = 14,
                comments = listOf(
                    SessionComment("c1", "malcolm", "Clean build sprint 🔥", "1h ago"),
                    SessionComment("c2", "sydney", "Let's gooo", "45m ago"),
                ),
                caption = "Shipped the race chart animation and timer overlay.",
            ),
            FocusSession(
                id = "seed-rjho-1",
                userHandle = "rjho",
                avatarColorHex = 0xFFC0705A,
                tag = "Academics",
                tagColorHex = 0xFFC0705A,
                durationSeconds = 3 * 3600 + 25 * 60,
                startedAtMillis = now - 5 * 3600_000L,
                dateLabel = "TODAY · 5:14 PM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 1,
                kudosCount = 19,
                comments = listOf(
                    SessionComment("c3", "krabbykai", "3h+ without touching your phone is crazy", "3h ago"),
                ),
                caption = "Deep problem set session, phone stayed face-down.",
            ),
            FocusSession(
                id = "seed-chloe-1",
                userHandle = "chloe",
                avatarColorHex = 0xFFA86597,
                tag = "math",
                tagColorHex = 0xFFA86597,
                durationSeconds = 4 * 3600 + 7 * 60,
                startedAtMillis = now - 14 * 3600_000L,
                dateLabel = "YESTERDAY · 9:30 PM",
                visibility = SessionVisibility.FRIENDS,
                syntheticSceneSeed = 2,
                kudosCount = 24,
                comments = emptyList(),
                caption = "Linear algebra review before midterm.",
            ),
            FocusSession(
                id = "seed-krabbykai-1",
                userHandle = "krabbykai",
                avatarColorHex = 0xFF85977A,
                tag = "Coding",
                tagColorHex = 0xFFC2A24E,
                durationSeconds = 5 * 3600 + 0 * 60,
                startedAtMillis = now - 26 * 3600_000L,
                dateLabel = "2D AGO · 11:37 PM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 3,
                kudosCount = 31,
                comments = listOf(
                    SessionComment("c4", "you", "5 hours straight?!", "1d ago"),
                ),
                caption = "Compiler lab + unit tests.",
            ),
            FocusSession(
                id = "seed-sydney-1",
                userHandle = "sydney",
                avatarColorHex = 0xFFC2A24E,
                tag = "IMM 703A",
                tagColorHex = 0xFF658BA8,
                durationSeconds = 3 * 3600 + 0 * 60,
                startedAtMillis = now - 36 * 3600_000L,
                dateLabel = "2D AGO · 7:18 PM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 4,
                kudosCount = 17,
                comments = emptyList(),
            ),
            FocusSession(
                id = "seed-you-1",
                userHandle = "you",
                avatarColorHex = 0xFFE8C95F,
                tag = "Coding",
                tagColorHex = 0xFFC2A24E,
                durationSeconds = 1 * 3600 + 48 * 60,
                startedAtMillis = now - 10 * 3600_000L,
                dateLabel = "TODAY · 11:20 AM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 5,
                kudosCount = 8,
                comments = listOf(
                    SessionComment("c5", "eddie", "Welcome to the Android lock-in!", "4h ago"),
                ),
                caption = "Morning deep work block.",
            ),
            FocusSession(
                id = "seed-you-2",
                userHandle = "you",
                avatarColorHex = 0xFFE8C95F,
                tag = "Studying",
                tagColorHex = 0xFF85977A,
                durationSeconds = 2 * 3600 + 15 * 60,
                startedAtMillis = now - 30 * 3600_000L,
                dateLabel = "YESTERDAY · 4:05 PM",
                visibility = SessionVisibility.GROUP,
                syntheticSceneSeed = 1,
                kudosCount = 11,
                comments = emptyList(),
            ),
            FocusSession(
                id = "seed-you-3",
                userHandle = "you",
                avatarColorHex = 0xFFE8C95F,
                tag = "Academics",
                tagColorHex = 0xFFC0705A,
                durationSeconds = 1 * 3600 + 25 * 60,
                startedAtMillis = now - 54 * 3600_000L,
                dateLabel = "3D AGO · 8:15 PM",
                visibility = SessionVisibility.PRIVATE,
                syntheticSceneSeed = 2,
                kudosCount = 0,
                comments = emptyList(),
            ),
        )

        val studyGroup = StudyGroup(
            id = "study-group",
            name = "Study group",
            dateRangeLabel = "THIS WEEK",
            inviteCode = "LAT-703",
            members = listOf(
                CompetitorMember(
                    handle = "rjho",
                    avatarColorHex = 0xFFC0705A,
                    dailyHours = listOf(1.5f, 4.68f, 0f, 5.25f, 8.91f, 6.9f, 5.66f),
                    tagBreakdown = listOf(
                        TagHourSlice("Academics", 19.36f, 0xFFC0705A),
                        TagHourSlice("Content", 8.59f, 0xFFA86597),
                        TagHourSlice("Other", 4.95f, 0xFF8E7BA6),
                    ),
                    streakWeeks = 9,
                    activeToday = true,
                ),
                CompetitorMember(
                    handle = "krabbykai",
                    avatarColorHex = 0xFF85977A,
                    dailyHours = listOf(3.08f, 4.66f, 5.17f, 3.87f, 3.04f, 2.71f, 5.36f),
                    tagBreakdown = listOf(
                        TagHourSlice("Studying", 13.67f, 0xFF85977A),
                        TagHourSlice("Writing", 8.28f, 0xFFA06C8A),
                        TagHourSlice("Coding", 5.94f, 0xFFC2A24E),
                    ),
                    streakWeeks = 11,
                    activeToday = true,
                ),
                CompetitorMember(
                    handle = "sydney",
                    avatarColorHex = 0xFFC2A24E,
                    dailyHours = listOf(7.15f, 3.15f, 0f, 2.54f, 1.95f, 6.86f, 2.17f),
                    tagBreakdown = listOf(
                        TagHourSlice("IMMUN 201", 11.53f, 0xFFC2A24E),
                        TagHourSlice("IMM 703A", 8.53f, 0xFFB0925C),
                        TagHourSlice("HTGAA", 3.76f, 0xFF87A75E),
                    ),
                    streakWeeks = 8,
                    activeToday = true,
                ),
                CompetitorMember(
                    handle = "malcolm",
                    avatarColorHex = 0xFF658BA8,
                    dailyHours = listOf(0.75f, 4.18f, 3.42f, 1.96f, 0.5f, 2.64f, 1.25f),
                    tagBreakdown = listOf(
                        TagHourSlice("Building", 14.7f, 0xFF87A75E),
                    ),
                    streakWeeks = 6,
                    activeToday = true,
                ),
                CompetitorMember(
                    handle = "you",
                    avatarColorHex = 0xFFE8C95F,
                    dailyHours = listOf(1.2f, 1.8f, 0.9f, 1.4f, 2.25f, 1.8f, 0.5f),
                    tagBreakdown = listOf(
                        TagHourSlice("Coding", 4.8f, 0xFFC2A24E),
                        TagHourSlice("Studying", 3.25f, 0xFF85977A),
                        TagHourSlice("Academics", 1.8f, 0xFFC0705A),
                    ),
                    streakWeeks = 4,
                    isCurrentUser = true,
                    activeToday = true,
                ),
                CompetitorMember(
                    handle = "rosie",
                    avatarColorHex = 0xFF8E7BA6,
                    dailyHours = listOf(1.32f, 1.18f, 0.9f, 0.66f, 2.01f, 0f, 0f),
                    tagBreakdown = listOf(
                        TagHourSlice("Heart", 2.67f, 0xFF6598A8),
                        TagHourSlice("Writer", 2.08f, 0xFFC2A24E),
                        TagHourSlice("Student", 1.32f, 0xFF7165A8),
                    ),
                    streakWeeks = 3,
                    activeToday = false,
                ),
            ),
        )

        val buildersGroup = StudyGroup(
            id = "cs-builders",
            name = "CS & Builders",
            dateRangeLabel = "THIS WEEK",
            inviteCode = "BLD-404",
            members = listOf(
                CompetitorMember(
                    handle = "eddie",
                    avatarColorHex = 0xFFC0705A,
                    dailyHours = listOf(2.1f, 3.8f, 4.2f, 3.0f, 5.1f, 4.4f, 2.9f),
                    tagBreakdown = listOf(TagHourSlice("Building", 18.0f, 0xFF87A75E), TagHourSlice("Coding", 7.5f, 0xFFC2A24E)),
                    streakWeeks = 10,
                ),
                CompetitorMember(
                    handle = "philan_jin",
                    avatarColorHex = 0xFFA86597,
                    dailyHours = listOf(1.4f, 2.9f, 3.3f, 2.2f, 4.0f, 3.1f, 1.8f),
                    tagBreakdown = listOf(TagHourSlice("Coding", 12.1f, 0xFFC2A24E), TagHourSlice("Other", 6.6f, 0xFF8E7BA6)),
                    streakWeeks = 6,
                ),
                CompetitorMember(
                    handle = "you",
                    avatarColorHex = 0xFFE8C95F,
                    dailyHours = listOf(1.2f, 1.8f, 0.9f, 1.4f, 2.25f, 1.8f, 0.5f),
                    tagBreakdown = listOf(
                        TagHourSlice("Coding", 4.8f, 0xFFC2A24E),
                        TagHourSlice("Studying", 3.25f, 0xFF85977A),
                        TagHourSlice("Academics", 1.8f, 0xFFC0705A),
                    ),
                    streakWeeks = 4,
                    isCurrentUser = true,
                ),
                CompetitorMember(
                    handle = "landon",
                    avatarColorHex = 0xFF658BA8,
                    dailyHours = listOf(0.5f, 1.4f, 1.1f, 0.8f, 1.9f, 0f, 0f),
                    tagBreakdown = listOf(TagHourSlice("Math", 4.2f, 0xFFC0705A), TagHourSlice("Other", 1.5f, 0xFF8E7BA6)),
                    streakWeeks = 2,
                    activeToday = false,
                ),
            ),
        )

        return LatentPersistedState(
            sessions = seededSessions,
            groups = listOf(studyGroup, buildersGroup),
            activeGroupId = studyGroup.id,
        )
    }
}
