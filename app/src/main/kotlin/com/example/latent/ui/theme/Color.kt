package com.example.latent.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Exact design tokens mirrored from Latent (TodayPalette.premium).
 * Ink canvas, warm paper white, and butter gold accent for record/action/emphasis.
 */
object LatentColors {
    val Bg = Color(0xFF0E0D0C)
    val Surface = Color(0xFF181614)
    val SurfaceElevated = Color(0xFF1E1C19)
    val Control = Color(0xFF22201D)
    val Border = Color(0x14FFFFFF)       // rgba(255,255,255, 0.08)
    val BorderStrong = Color(0x26FFFFFF) // rgba(255,255,255, 0.15)

    val Paper = Color(0xFFF7F3EA)
    val Text2 = Color(0xFFB5B0A7)
    val Text3 = Color(0xFF6E6A64)

    val Accent = Color(0xFFE8C95F)
    val OnAccent = Color(0xFF1A1508)
    val Recording = Color(0xFFF2555A)
    val Success = Color(0xFF85977A)

    // Heatmap intensity tiers (Butter Gold opacity ladder)
    val Heat0 = Control
    val Heat1 = Color(0x47E8C95F) // 28%
    val Heat2 = Color(0x80E8C95F) // 50%
    val Heat3 = Color(0xBDE8C95F) // 74%
    val Heat4 = Accent

    // Default tag colors from Latent
    val TagAcademics = Color(0xFFC0705A)
    val TagContent = Color(0xFFA86597)
    val TagBusiness = Color(0xFF85977A)
    val TagMedSchool = Color(0xFF658BA8)
    val TagOther = Color(0xFF8E7BA6)
    val TagCoding = Color(0xFFC2A24E)
    val TagOlive = Color(0xFF87A75E)
}
