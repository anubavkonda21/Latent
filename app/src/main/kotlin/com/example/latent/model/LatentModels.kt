package com.example.latent.model

import kotlinx.serialization.Serializable

@Serializable
enum class TimerMode(val label: String) {
    STOPWATCH("Stopwatch"),
    TIMER("Timer"),
    POMODORO("Pomodoro"),
}

enum class PomodoroPhase(val label: String) {
    FOCUS("Focus"),
    BREAK("Break"),
}

@Serializable
enum class SessionVisibility(val label: String, val subtitle: String) {
    PRIVATE("Private", "Only you can see this"),
    FRIENDS("Friends", "Shared to your friends' feed"),
    GROUP("Study group", "Shared to feed & group race"),
}

@Serializable
enum class StickerStyle(val label: String) {
    NONE("None"),
    CLASSIC("Classic"),
    TAG_DURATION("Tag + duration"),
    DURATION_DATE("Duration + date"),
    DURATION("Duration"),
    TAG("Tag"),
}

@Serializable
enum class TimerOverlayStyle(val label: String) {
    NONE("None"),
    TIMER("Timer"),
    STOPWATCH("Stopwatch"),
    CLOCK("Clock"),
    RING("Ring"),
}

enum class StatsTimeframe(val label: String) {
    DAY("Day"),
    WEEK("Week"),
    MONTH("Month"),
    ALL_TIME("All time"),
}

@Serializable
data class FocusTag(
    val name: String,
    val colorHex: Long,
)

@Serializable
data class SessionComment(
    val id: String,
    val authorHandle: String,
    val text: String,
    val timestampLabel: String,
)

@Serializable
data class FocusSession(
    val id: String,
    val userHandle: String,
    val avatarColorHex: Long,
    val tag: String,
    val tagColorHex: Long,
    val durationSeconds: Int,
    val startedAtMillis: Long,
    val dateLabel: String,
    val visibility: SessionVisibility = SessionVisibility.GROUP,
    val isCameraOn: Boolean = true,
    val framePaths: List<String> = emptyList(),
    val syntheticSceneSeed: Int = 0,
    val stickerStyle: StickerStyle = StickerStyle.CLASSIC,
    val timerOverlayStyle: TimerOverlayStyle = TimerOverlayStyle.NONE,
    val trimStartFrac: Float = 0f,
    val trimEndFrac: Float = 1f,
    val playbackSpeed: Float = 1f,
    val kudosCount: Int = 0,
    val hasUserKudos: Boolean = false,
    val comments: List<SessionComment> = emptyList(),
    val caption: String = "",
)

@Serializable
data class FriendLiveStatus(
    val handle: String,
    val avatarColorHex: Long,
    val tag: String,
    val elapsedSeconds: Int,
    val isCameraOn: Boolean = true,
)

@Serializable
data class TagHourSlice(
    val tag: String,
    val hours: Float,
    val colorHex: Long,
)

@Serializable
data class CompetitorMember(
    val handle: String,
    val avatarColorHex: Long,
    val dailyHours: List<Float>, // 7 values for Sun..Sat
    val tagBreakdown: List<TagHourSlice>,
    val streakWeeks: Int,
    val nudgedToday: Boolean = false,
    val isCurrentUser: Boolean = false,
    val activeToday: Boolean = true,
) {
    val totalHours: Float get() = dailyHours.sum()
}

@Serializable
data class StudyGroup(
    val id: String,
    val name: String,
    val dateRangeLabel: String,
    val inviteCode: String,
    val members: List<CompetitorMember>,
)

@Serializable
data class NudgeNotification(
    val id: String,
    val senderHandle: String,
    val message: String,
    val timeLabel: String = "now",
)

@Serializable
data class BlockedAppConfig(
    val packageName: String,
    val appName: String,
    val isBlocked: Boolean,
)

@Serializable
data class LatentPersistedState(
    val userHandle: String = "you",
    val userAvatarColorHex: Long = 0xFFE8C95F,
    val goalMinutes: Int = 50,
    val pomodoroFocusMinutes: Int = 25,
    val pomodoroBreakMinutes: Int = 5,
    val autoDimEnabled: Boolean = true,
    val pauseOnAppSwitch: Boolean = true,
    val appBlockerEnabled: Boolean = true,
    val selectedTagName: String = "Coding",
    val selectedVisibility: SessionVisibility = SessionVisibility.GROUP,
    val tags: List<FocusTag> = defaultTags(),
    val sessions: List<FocusSession> = emptyList(),
    val groups: List<StudyGroup> = emptyList(),
    val activeGroupId: String = "study-group",
    val blockedApps: List<BlockedAppConfig> = defaultBlockedApps(),
)

fun defaultTags(): List<FocusTag> = listOf(
    FocusTag("Coding", 0xFFC2A24E),
    FocusTag("Academics", 0xFFC0705A),
    FocusTag("Studying", 0xFF85977A),
    FocusTag("Content", 0xFFA86597),
    FocusTag("Med School", 0xFF658BA8),
    FocusTag("Building", 0xFF87A75E),
    FocusTag("Other", 0xFF8E7BA6),
)

fun defaultBlockedApps(): List<BlockedAppConfig> = listOf(
    BlockedAppConfig("com.instagram.android", "Instagram", true),
    BlockedAppConfig("com.zhiliaoapp.musically", "TikTok", true),
    BlockedAppConfig("com.google.android.youtube", "YouTube", true),
    BlockedAppConfig("com.twitter.android", "X (Twitter)", true),
    BlockedAppConfig("com.reddit.frontpage", "Reddit", false),
    BlockedAppConfig("com.snapchat.android", "Snapchat", false),
)
