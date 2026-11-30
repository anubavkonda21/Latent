package com.example.latent

import com.example.latent.model.CompetitorMember
import com.example.latent.model.FocusSession
import com.example.latent.model.FriendRequest
import com.example.latent.model.LatentPersistedState
import com.example.latent.model.PomodoroPhase
import com.example.latent.model.SessionVisibility
import com.example.latent.model.TagHourSlice
import com.example.latent.model.TimerMode
import com.example.latent.security.AuthLockoutTracker
import com.example.latent.security.LatentSecurity
import com.example.latent.ui.RecorderUiState
import com.example.latent.ui.RecordingPhase
import com.example.latent.util.Formatters
import com.example.latent.util.ReferralLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LatentUnitTest {

    @Test
    fun formatHms_formatsHoursMinutesSeconds() {
        assertEquals("0:00:00", Formatters.formatHms(0))
        assertEquals("0:01:05", Formatters.formatHms(65))
        assertEquals("1:52:10", Formatters.formatHms(1 * 3600 + 52 * 60 + 10))
    }

    @Test
    fun formatHoursMinutes_formatsCompact() {
        assertEquals("45m", Formatters.formatHoursMinutes(45))
        assertEquals("2h 51m", Formatters.formatHoursMinutes(171))
    }

    @Test
    fun competitorTotalHours_sumsDailyHours() {
        val member = CompetitorMember(
            handle = "rjho",
            avatarColorHex = 0xFFC0705A,
            dailyHours = listOf(1.5f, 4.5f, 0f, 5.0f, 8.0f, 7.0f, 6.0f),
            tagBreakdown = listOf(TagHourSlice("Academics", 32.0f, 0xFFC0705A)),
            streakWeeks = 9,
        )
        assertEquals(32.0f, member.totalHours, 0.001f)
    }

    @Test
    fun blankForUser_startsWithEmptyCanvas() {
        val state = LatentPersistedState.blankForUser(
            uid = "uid-123",
            handle = "anubav",
            displayName = "Anubav",
            email = "anubav@example.com",
            photoUrl = "",
        )
        assertEquals("uid-123", state.uid)
        assertTrue(state.sessions.isEmpty())
        assertTrue(state.groups.isEmpty())
        assertEquals(0, state.streakWeeks)
    }

    @Test
    fun pomodoroBreak_stopsCameraCaptureWhileRecording() {
        val focusState = RecorderUiState(
            phase = RecordingPhase.RECORDING,
            timerMode = TimerMode.POMODORO,
            pomodoroPhase = PomodoroPhase.FOCUS,
            isCameraOn = true,
        )
        assertFalse(focusState.isPomodoroBreak)
        assertTrue(focusState.isCameraCaptureAllowed)

        val breakState = focusState.copy(pomodoroPhase = PomodoroPhase.BREAK)
        assertTrue(breakState.isPomodoroBreak)
        assertFalse(breakState.isCameraCaptureAllowed)

        val pausedBreakState = breakState.copy(phase = RecordingPhase.PAUSED)
        assertFalse(pausedBreakState.isPomodoroBreak)
        assertFalse(pausedBreakState.isCameraCaptureAllowed)
    }

    @Test
    fun referralLinks_generateAndExtractCodesCleanly() {
        val generated = ReferralLinks.generateCandidateCode()
        assertTrue(ReferralLinks.isValidReferralCode(generated))

        assertEquals("LAT-7H2K9Q", ReferralLinks.extractReferralCode("lat-7h2k9q"))
        assertEquals(
            "LAT-7H2K9Q",
            ReferralLinks.extractReferralCode("https://latent.app/add?ref=LAT-7H2K9Q"),
        )
        assertEquals(
            "LAT-7H2K9Q",
            ReferralLinks.extractReferralCode("Add me! Use code LAT-7H2K9Q or tap latent://add?ref=LAT-7H2K9Q"),
        )
        assertEquals(null, ReferralLinks.extractReferralCode("@anubav"))
        assertEquals(
            ReferralLinks.GITHUB_REPO_URL,
            ReferralLinks.buildFriendInviteLink("lat-7h2k9q"),
        )
        val shareMsg = ReferralLinks.buildShareInviteMessage("anubav", "LAT-7H2K9Q")
        assertTrue(shareMsg.contains(ReferralLinks.GITHUB_REPO_URL))
        assertTrue(shareMsg.contains("star", ignoreCase = true))
        assertTrue(shareMsg.contains("LAT-7H2K9Q"))
    }

    @Test
    fun focusSession_multiCategoryDestinationsAndSharedFramesWorkTogether() {
        val session = FocusSession(
            id = "s-1",
            userHandle = "anubav",
            avatarColorHex = 0xFFE8C95F,
            tag = "Coding",
            tagColorHex = 0xFFC2A24E,
            durationSeconds = 1800,
            startedAtMillis = 1_700_000_000_000L,
            dateLabel = "Today",
            visibility = SessionVisibility.GROUP,
            groupId = "grp-1",
            sharedWithFriends = true,
            sharedGroupIds = listOf("grp-1", "grp-2"),
            sharedFrames = listOf("frameA", "frameB"),
        )
        assertTrue(session.sharesWithFriends())
        assertTrue(session.sharesWithGroups())
        assertEquals(listOf("grp-1", "grp-2"), session.effectiveGroupIds())
        assertEquals(2, session.sharedFrames.size)

        val req = FriendRequest(
            fromUid = "uid-b",
            fromHandle = "friendb",
            toUid = "uid-a",
            toHandle = "frienda",
            viaCode = "LAT-7H2K9Q",
            createdAtMillis = 1_700_000_000_000L,
        )
        assertEquals("uid-b", req.fromUid)
        assertEquals("uid-a", req.toUid)
    }

    @Test
    fun latentSecurity_pbkdf2DerivesDomainSeparatedAndWipesInput() {
        val pw1 = "StrongPass#2026".toCharArray()
        val pw2 = "StrongPass#2026".toCharArray()
        val pwOtherHandle = "StrongPass#2026".toCharArray()

        val key1 = LatentSecurity.deriveHardenedAuthKey("anubav", pw1)
        val key2 = LatentSecurity.deriveHardenedAuthKey("@Anubav", pw2)
        val keyOther = LatentSecurity.deriveHardenedAuthKey("other_user", pwOtherHandle)

        assertEquals(key1, key2)
        assertNotEquals(key1, keyOther)
        assertTrue(pw1.all { it == '\u0000' })
        assertNull(LatentSecurity.validateStrongPassword("StrongPass#2026"))
        assertTrue(LatentSecurity.validateStrongPassword("weak") != null)
        assertTrue(LatentSecurity.isHandleAuthEmail("anubav@auth.latent.app"))
    }

    @Test
    fun authLockoutTracker_enforcesCooldownAfterFiveFailures() {
        var nowMs = 1_000_000L
        val tracker = AuthLockoutTracker(context = null, nowProvider = { nowMs })
        repeat(4) {
            assertEquals(0, tracker.recordFailure("anubav"))
        }
        assertEquals(0, tracker.remainingLockoutSeconds("anubav"))
        val cooldown = tracker.recordFailure("anubav")
        assertEquals(30, cooldown)
        assertTrue(tracker.remainingLockoutSeconds("anubav") > 0)

        nowMs += 31_000L
        assertEquals(0, tracker.remainingLockoutSeconds("anubav"))
        tracker.recordSuccess("anubav")
        assertEquals(0, tracker.recordFailure("anubav"))
    }
}
