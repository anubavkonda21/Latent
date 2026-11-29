package com.example.latent

import com.example.latent.model.CompetitorMember
import com.example.latent.model.LatentPersistedState
import com.example.latent.model.TagHourSlice
import com.example.latent.util.Formatters
import org.junit.Assert.assertEquals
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
}
