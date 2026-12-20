package com.example.ui.risk

/**
 * Single risk vocabulary shared by every colored surface in the app.
 *
 * The three states are ordered by severity so a section can always fall back
 * to the worst condition it contains ("worst condition wins").
 *
 * - [SAFE]     favorable conditions (green)
 * - [CAUTION]  conditions that require attention / extra gear (yellow)
 * - [DANGER]   high danger conditions (red)
 */
enum class RiskLevel(val severity: Int) {
    SAFE(0),
    CAUTION(1),
    DANGER(2);

    fun isAtLeast(other: RiskLevel): Boolean = severity >= other.severity
}

/**
 * Every independent domain measurement that can influence a section's color.
 * Used to explain why a section is yellow/red without re-computing thresholds.
 */
enum class RiskMetric {
    WIND,
    TEMPERATURE,
    OXYGEN,
    PRECIPITATION,
    SNOWFALL,
    UV,
    VISIBILITY,
    HUMIDITY,
    DEW_POINT,
    CAPE,
    THUNDER,
    FREEZING_LEVEL,
    PRESSURE,
    LIGHTNING,
    AVALANCHE,
    WHITEOUT,
    FROSTBITE,
    COMPOSITE
}

/** A single metric that contributes to an aggregated section risk. */
data class RiskReason(
    val metric: RiskMetric,
    val level: RiskLevel
)

/**
 * Result of [RiskAggregation.combine]: the final level of a section and the
 * metrics responsible for reaching that level.
 */
data class RiskAssessment(
    val level: RiskLevel,
    val reasons: List<RiskReason> = emptyList()
)
