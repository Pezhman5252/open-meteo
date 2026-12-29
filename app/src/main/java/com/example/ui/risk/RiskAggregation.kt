package com.example.ui.risk

import com.example.ui.util.SafetyStatus

/**
 * Aggregation helpers that guarantee the "worst condition wins" rule:
 * a section can never be safer than its worst contributing metric.
 */
object RiskAggregation {

    /** Highest severity among [levels]; `null` entries are ignored. */
    fun worstOf(vararg levels: RiskLevel?): RiskLevel? = worstOf(levels.asIterable())

    /** Highest severity among [levels]; returns `null` only if all are unknown. */
    fun worstOf(levels: Iterable<RiskLevel?>): RiskLevel? =
        levels.filterNotNull().maxByOrNull { it.severity }

    /** Maps the composite engine status to the shared 3-level vocabulary. */
    fun of(status: SafetyStatus): RiskLevel = when (status) {
        SafetyStatus.GREEN -> RiskLevel.SAFE
        SafetyStatus.YELLOW -> RiskLevel.CAUTION
        SafetyStatus.RED -> RiskLevel.DANGER
    }

    /** Canonical score bands: 0..29 safe, 30..59 caution, 60..100 danger. */
    fun ofScore(score: Int): RiskLevel = when {
        score >= 60 -> RiskLevel.DANGER
        score >= 30 -> RiskLevel.CAUTION
        else -> RiskLevel.SAFE
    }

    /** Lowest score that is consistent with [level] (used to keep score and color aligned). */
    fun floorScore(level: RiskLevel): Int = when (level) {
        RiskLevel.SAFE -> 0
        RiskLevel.CAUTION -> 30
        RiskLevel.DANGER -> 60
    }

    /**
     * Final section level: the worst of the composite engine status and every
     * section-level metric. Unknown (`null`) metrics are ignored.
     */
    fun combine(engineStatus: SafetyStatus, metrics: Iterable<RiskLevel?>): RiskLevel =
        worstOf(of(engineStatus), worstOf(metrics) ?: RiskLevel.SAFE) ?: RiskLevel.SAFE

    /** Metrics that reached [level], in the order they were supplied. */
    fun reasonsAtLevel(reasons: Iterable<RiskReason>, level: RiskLevel): List<RiskReason> =
        reasons.filter { it.level == level }.distinctBy { it.metric }

    /**
     * Builds a [RiskAssessment] from metric-level reasons alone (no composite
     * engine status). The result level is the worst reason supplied.
     */
    fun assess(reasons: Iterable<RiskReason>): RiskAssessment {
        val reasonList = reasons.toList()
        val level = worstOf(reasonList.map { it.level }) ?: RiskLevel.SAFE
        return RiskAssessment(
            level = level,
            reasons = reasonList.filter { it.level == level }
        )
    }

    /**
     * Builds a [RiskAssessment] from the composite engine status plus all
     * metric-level reasons. The result level is the worst of both sources.
     */
    fun combine(
        engineStatus: SafetyStatus,
        reasons: Iterable<RiskReason>
    ): RiskAssessment {
        val reasonList = reasons.toList()
        val level = worstOf(
            of(engineStatus),
            worstOf(reasonList.map { it.level })
        ) ?: RiskLevel.SAFE
        return RiskAssessment(
            level = level,
            reasons = reasonList.filter { it.level == level }
        )
    }
}
