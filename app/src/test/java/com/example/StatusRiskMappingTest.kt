package com.example

import com.example.ui.risk.RiskLevel
import com.example.ui.screens.resolveHourlyAlertLevel
import com.example.ui.screens.resolveImmediateRiskLevel
import com.example.ui.screens.ticketStatusRiskLevel
import com.example.ui.util.SafetyStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatusRiskMappingTest {

    @Test
    fun hourlyAlertLevelUsesEngineStatusAndCentralDangerBand() {
        // A red engine status is always danger even with a low displayed index.
        assertEquals(RiskLevel.DANGER, resolveHourlyAlertLevel(SafetyStatus.RED, 0))
        assertEquals(RiskLevel.DANGER, resolveHourlyAlertLevel(SafetyStatus.RED, 59))

        // Yellow/other alert blocks stay caution below the central 60 danger band.
        assertEquals(RiskLevel.CAUTION, resolveHourlyAlertLevel(SafetyStatus.YELLOW, 0))
        assertEquals(RiskLevel.CAUTION, resolveHourlyAlertLevel(SafetyStatus.YELLOW, 59))
        assertEquals(RiskLevel.CAUTION, resolveHourlyAlertLevel(SafetyStatus.GREEN, 10))

        // Reaching the central hazard danger boundary promotes the alert to danger.
        assertEquals(RiskLevel.DANGER, resolveHourlyAlertLevel(SafetyStatus.YELLOW, 60))
        assertEquals(RiskLevel.DANGER, resolveHourlyAlertLevel(SafetyStatus.YELLOW, 100))
        assertEquals(RiskLevel.DANGER, resolveHourlyAlertLevel(SafetyStatus.GREEN, 60))
    }

    @Test
    fun ticketStatusMappingKeepsOpenStatusNeutral() {
        assertEquals(RiskLevel.SAFE, ticketStatusRiskLevel("resolved"))
        assertEquals(RiskLevel.CAUTION, ticketStatusRiskLevel("in_progress"))
        assertNull(ticketStatusRiskLevel("open"))
        assertNull(ticketStatusRiskLevel(null))
        assertNull(ticketStatusRiskLevel("unknown"))
    }

    @Test
    fun immediateRiskMappingKeepsUnknownNeutral() {
        assertEquals(RiskLevel.DANGER, resolveImmediateRiskLevel("بسیار بالا"))
        assertEquals(RiskLevel.DANGER, resolveImmediateRiskLevel("بالا"))
        assertEquals(RiskLevel.CAUTION, resolveImmediateRiskLevel("متوسط"))
        assertEquals(RiskLevel.SAFE, resolveImmediateRiskLevel("عادی"))
        // Missing/unrecognized labels must never resolve to green.
        assertNull(resolveImmediateRiskLevel("نامشخص"))
        assertNull(resolveImmediateRiskLevel(""))
        assertNull(resolveImmediateRiskLevel("unknown"))
    }
}
