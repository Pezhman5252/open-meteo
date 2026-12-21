package com.example.ui.risk

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/**
 * Resolved colors for one risk level in one theme (dark or light).
 *
 * Always resolve colors through [RiskPalette.tone] / [RiskPalette.tint]
 * instead of hard-coding hex values in UI code.
 */
@Immutable
data class RiskTone(
    /** Primary accent: icons, values, labels, meters. */
    val tint: Color,
    /** Card/panel background fill. */
    val container: Color,
    /** Card/panel border stroke. */
    val border: Color,
    /** Track / inactive segment background. */
    val track: Color
)

/**
 * The only place in the app where risk colors are defined.
 *
 * Dark-theme tints are vivid neon tones tuned for the near-black backgrounds;
 * light-theme tints are deep tones that stay readable on white surfaces and
 * light backgrounds. Every tint is validated for WCAG AA contrast against the
 * theme's surface/background and against its own tinted container.
 */
object RiskPalette {

    private val SafeDark = Color(0xFF00FF87)
    private val SafeLight = Color(0xFF166534)

    private val CautionDark = Color(0xFFFFD54F)
    private val CautionLight = Color(0xFF92400E)

    private val DangerDark = Color(0xFFFF5252)
    private val DangerLight = Color(0xFFB91C1C)

    private val NeutralDark = Color(0xFF94A3B8)
    private val NeutralLight = Color(0xFF475569)

    private const val DARK_CONTAINER_ALPHA = 0.10f
    private const val DARK_BORDER_ALPHA = 0.32f
    private const val DARK_TRACK_ALPHA = 0.16f
    private const val LIGHT_CONTAINER_ALPHA = 0.07f
    private const val LIGHT_BORDER_ALPHA = 0.40f
    private const val LIGHT_TRACK_ALPHA = 0.14f

    /**
     * Accent color for [level] in the active theme.
     * A `null` level means "unknown / not applicable" and resolves to a
     * neutral slate so missing data is never mistaken for a green "safe" state.
     */
    fun tint(level: RiskLevel?, isDark: Boolean): Color = when (level) {
        RiskLevel.SAFE -> if (isDark) SafeDark else SafeLight
        RiskLevel.CAUTION -> if (isDark) CautionDark else CautionLight
        RiskLevel.DANGER -> if (isDark) DangerDark else DangerLight
        null -> if (isDark) NeutralDark else NeutralLight
    }

    /** Complete [RiskTone] for [level] in the active theme. */
    fun tone(level: RiskLevel?, isDark: Boolean): RiskTone {
        val tint = tint(level, isDark)
        return RiskTone(
            tint = tint,
            container = tint.copy(alpha = if (isDark) DARK_CONTAINER_ALPHA else LIGHT_CONTAINER_ALPHA),
            border = tint.copy(alpha = if (isDark) DARK_BORDER_ALPHA else LIGHT_BORDER_ALPHA),
            track = tint.copy(alpha = if (isDark) DARK_TRACK_ALPHA else LIGHT_TRACK_ALPHA)
        )
    }
}
