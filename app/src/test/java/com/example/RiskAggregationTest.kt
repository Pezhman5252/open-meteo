package com.example

import com.example.ui.risk.RiskAggregation
import com.example.ui.risk.RiskLevel
import com.example.ui.risk.RiskMetric
import com.example.ui.risk.RiskReason
import com.example.ui.util.SafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RiskAggregationTest {

    @Test
    fun worstOfIgnoresUnknowns() {
        assertNull(RiskAggregation.worstOf(null, null))
        assertEquals(RiskLevel.SAFE, RiskAggregation.worstOf(null, RiskLevel.SAFE))
        assertEquals(RiskLevel.CAUTION, RiskAggregation.worstOf(RiskLevel.SAFE, null, RiskLevel.CAUTION))
        assertEquals(RiskLevel.DANGER, RiskAggregation.worstOf(RiskLevel.CAUTION, RiskLevel.DANGER, RiskLevel.SAFE))
    }

    @Test
    fun statusMapping() {
        assertEquals(RiskLevel.SAFE, RiskAggregation.of(SafetyStatus.GREEN))
        assertEquals(RiskLevel.CAUTION, RiskAggregation.of(SafetyStatus.YELLOW))
        assertEquals(RiskLevel.DANGER, RiskAggregation.of(SafetyStatus.RED))
    }

    @Test
    fun scoreBands() {
        assertEquals(RiskLevel.SAFE, RiskAggregation.ofScore(-5))
        assertEquals(RiskLevel.SAFE, RiskAggregation.ofScore(0))
        assertEquals(RiskLevel.SAFE, RiskAggregation.ofScore(29))
        assertEquals(RiskLevel.CAUTION, RiskAggregation.ofScore(30))
        assertEquals(RiskLevel.CAUTION, RiskAggregation.ofScore(59))
        assertEquals(RiskLevel.DANGER, RiskAggregation.ofScore(60))
        assertEquals(RiskLevel.DANGER, RiskAggregation.ofScore(100))
        assertEquals(RiskLevel.DANGER, RiskAggregation.ofScore(150))
    }

    @Test
    fun floorScoreMatchesBands() {
        assertEquals(0, RiskAggregation.floorScore(RiskLevel.SAFE))
        assertEquals(30, RiskAggregation.floorScore(RiskLevel.CAUTION))
        assertEquals(60, RiskAggregation.floorScore(RiskLevel.DANGER))
    }

    @Test
    fun combineNeverReturnsSaferThanWorstMetric() {
        assertEquals(
            RiskLevel.CAUTION,
            RiskAggregation.combine(SafetyStatus.GREEN, listOf(RiskLevel.SAFE, RiskLevel.CAUTION))
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskAggregation.combine(SafetyStatus.GREEN, listOf(RiskLevel.CAUTION, RiskLevel.DANGER))
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskAggregation.combine(SafetyStatus.RED, listOf(RiskLevel.SAFE))
        )
        assertEquals(
            RiskLevel.CAUTION,
            RiskAggregation.combine(SafetyStatus.YELLOW, listOf(RiskLevel.SAFE, null))
        )
        assertEquals(
            RiskLevel.SAFE,
            RiskAggregation.combine(SafetyStatus.GREEN, listOf(null, RiskLevel.SAFE))
        )
        assertEquals(
            RiskLevel.DANGER,
            RiskAggregation.combine(SafetyStatus.YELLOW, listOf(RiskLevel.DANGER))
        )
    }

    @Test
    fun combineAssessmentKeepsReasonsAtFinalLevel() {
        val reasons = listOf(
            RiskReason(RiskMetric.WIND, RiskLevel.CAUTION),
            RiskReason(RiskMetric.OXYGEN, RiskLevel.DANGER),
            RiskReason(RiskMetric.UV, RiskLevel.DANGER),
            RiskReason(RiskMetric.PRECIPITATION, RiskLevel.SAFE)
        )
        val assessment = RiskAggregation.combine(SafetyStatus.YELLOW, reasons)
        assertEquals(RiskLevel.DANGER, assessment.level)
        assertEquals(
            listOf(RiskMetric.OXYGEN, RiskMetric.UV),
            assessment.reasons.map { it.metric }
        )
    }

    @Test
    fun combineAssessmentFallsBackToEngineStatusWhenMetricsAreCalmer() {
        val reasons = listOf(
            RiskReason(RiskMetric.WIND, RiskLevel.SAFE),
            RiskReason(RiskMetric.OXYGEN, RiskLevel.CAUTION)
        )
        val assessment = RiskAggregation.combine(SafetyStatus.RED, reasons)
        assertEquals(RiskLevel.DANGER, assessment.level)
        // No metric reached DANGER, so the composite status is the reason.
        assertEquals(emptyList<RiskReason>(), assessment.reasons)
    }

    @Test
    fun assessUsesWorstMetricAndKeepsReasonsAtThatLevel() {
        val reasons = listOf(
            RiskReason(RiskMetric.WIND, RiskLevel.SAFE),
            RiskReason(RiskMetric.OXYGEN, RiskLevel.CAUTION),
            RiskReason(RiskMetric.UV, RiskLevel.DANGER)
        )
        val assessment = RiskAggregation.assess(reasons)
        assertEquals(RiskLevel.DANGER, assessment.level)
        assertEquals(listOf(RiskMetric.UV), assessment.reasons.map { it.metric })
    }

    @Test
    fun assessWithOnlySafeReasonsIsSafe() {
        val assessment = RiskAggregation.assess(
            listOf(RiskReason(RiskMetric.WIND, RiskLevel.SAFE))
        )
        assertEquals(RiskLevel.SAFE, assessment.level)
        assertEquals(listOf(RiskMetric.WIND), assessment.reasons.map { it.metric })
    }

    @Test
    fun assessWithoutReasonsIsSafe() {
        val assessment = RiskAggregation.assess(emptyList())
        assertEquals(RiskLevel.SAFE, assessment.level)
        assertEquals(emptyList<RiskReason>(), assessment.reasons)
    }

    @Test
    fun reasonsAtLevelFiltersAndDeduplicates() {
        val reasons = listOf(
            RiskReason(RiskMetric.WIND, RiskLevel.DANGER),
            RiskReason(RiskMetric.WIND, RiskLevel.DANGER),
            RiskReason(RiskMetric.UV, RiskLevel.CAUTION),
            RiskReason(RiskMetric.CAPE, RiskLevel.DANGER)
        )
        assertEquals(
            listOf(RiskMetric.WIND, RiskMetric.CAPE),
            RiskAggregation.reasonsAtLevel(reasons, RiskLevel.DANGER).map { it.metric }
        )
    }
}
