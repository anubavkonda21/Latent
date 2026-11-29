package com.example.latent.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object Formatters {
    fun formatHms(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val h = safe / 3600
        val m = (safe % 3600) / 60
        val s = safe % 60
        return "%d:%02d:%02d".format(Locale.US, h, m, s)
    }

    fun formatMs(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val m = safe / 60
        val s = safe % 60
        return "%d:%02d".format(Locale.US, m, s)
    }

    fun formatClockCompact(totalSeconds: Int): String {
        return if (totalSeconds >= 3600) formatHms(totalSeconds) else formatMs(totalSeconds)
    }

    fun formatHoursMinutes(totalMinutes: Int): String {
        val safe = totalMinutes.coerceAtLeast(0)
        val h = safe / 60
        val m = safe % 60
        return if (h > 0) "${h}h ${m}m" else "${m}m"
    }

    fun formatHoursFloat(hours: Float): String {
        val totalMin = (hours * 60f).toInt().coerceAtLeast(0)
        return formatHoursMinutes(totalMin)
    }

    fun formatDateLabel(epochMillis: Long): String {
        val fmt = SimpleDateFormat("MMM d · h:mm a", Locale.US)
        return fmt.format(Date(epochMillis)).uppercase(Locale.US)
    }

    fun formatWallClock(epochMillis: Long): Pair<String, String> {
        val timeFmt = SimpleDateFormat("h:mm:ss", Locale.US)
        val amPmFmt = SimpleDateFormat("a", Locale.US)
        val d = Date(epochMillis)
        return timeFmt.format(d) to amPmFmt.format(d).uppercase(Locale.US)
    }
}
