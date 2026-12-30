package com.vision.ai.core

import androidx.compose.ui.graphics.Color

data class HudThemePalette(
    val id: String,
    val name: String,
    val primary: Color,
    val secondary: Color,
    val accent: Color,
    val background: Color = Color(0xFF030712),
    val surface: Color = Color(0xFF0B1424),
    val surfaceElevated: Color = Color(0xFF111E33),
    val textPrimary: Color = Color(0xFFF1F5F9),
    val textMuted: Color = Color(0xFF94A3B8)
)

/**
 * Merged open-source HUD theme presets inspired by Duix-Avatar, OpenJarvis, and OpenUltron.
 */
object HudThemes {
    val ITACHI_GOLD = HudThemePalette("gold", "Gold", Color(0xFFFFC233), Color(0xFFFF9A1F), Color(0xFFFFE8B0),
        background = Color(0xFF060302), surface = Color(0xFF1C0F06), surfaceElevated = Color(0xFF2B180A))
    val CRIMSON = HudThemePalette("crimson", "Crimson", Color(0xFFFF3B4E), Color(0xFFC9182B), Color(0xFFFFB0A8),
        background = Color(0xFF060203), surface = Color(0xFF1C070A), surfaceElevated = Color(0xFF2B0C11))
    val CYAN = HudThemePalette("cyan", "Cyan", Color(0xFF00E5FF), Color(0xFF00B8D4), Color(0xFFB0F4FF),
        background = Color(0xFF02060A), surface = Color(0xFF0B1424), surfaceElevated = Color(0xFF111E33))

    val ALL = listOf(ITACHI_GOLD, CRIMSON, CYAN)

    fun byId(id: String): HudThemePalette = ALL.firstOrNull { it.id == id } ?: ITACHI_GOLD
}
