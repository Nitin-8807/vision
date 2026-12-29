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
    val VISION_CYAN = HudThemePalette(
        id = "vision_cyan",
        name = "VISION Cyan",
        primary = Color(0xFF00E5FF),
        secondary = Color(0xFF00B8D4),
        accent = Color(0xFF00E676)
    )
    val JARVIS_ARC = HudThemePalette(
        id = "jarvis_arc",
        name = "JARVIS Arc Gold",
        primary = Color(0xFFFFC107),
        secondary = Color(0xFF00E5FF),
        accent = Color(0xFFFF9100)
    )
    val ULTRON_CRIMSON = HudThemePalette(
        id = "ultron_crimson",
        name = "ULTRON Crimson",
        primary = Color(0xFFFF1744),
        secondary = Color(0xFFFF5252),
        accent = Color(0xFFFF9100)
    )
    val MATRIX_EMERALD = HudThemePalette(
        id = "matrix_emerald",
        name = "EMERALD Core",
        primary = Color(0xFF00E676),
        secondary = Color(0xFF1DE9B6),
        accent = Color(0xFF00E5FF)
    )
    val QUANTUM_VIOLET = HudThemePalette(
        id = "quantum_violet",
        name = "QUANTUM Violet",
        primary = Color(0xFFBB86FC),
        secondary = Color(0xFF7C4DFF),
        accent = Color(0xFF00E5FF)
    )
    val STARK_ICE = HudThemePalette(
        id = "stark_ice",
        name = "STARK Ice",
        primary = Color(0xFF80D8FF),
        secondary = Color(0xFF40C4FF),
        accent = Color(0xFFEA80FC)
    )
    val PULSE_MAGENTA = HudThemePalette(
        id = "pulse_magenta",
        name = "PULSE Magenta",
        primary = Color(0xFFFF4081),
        secondary = Color(0xFFE040FB),
        accent = Color(0xFF00E5FF)
    )

    val ALL: List<HudThemePalette> = listOf(
        VISION_CYAN,
        JARVIS_ARC,
        ULTRON_CRIMSON,
        MATRIX_EMERALD,
        QUANTUM_VIOLET,
        STARK_ICE,
        PULSE_MAGENTA
    )

    fun byId(id: String): HudThemePalette = ALL.firstOrNull { it.id == id } ?: VISION_CYAN
}
