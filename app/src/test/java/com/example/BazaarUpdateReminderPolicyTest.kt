package com.example

import com.example.ui.util.BazaarUpdaterManager
import com.farsitel.bazaar.updater.NewVersionState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-JVM tests for the Bazaar update-reminder policy
 * (the only logic that decides WHETHER to show the dialog —
 * the SDK service calls are exercised live on device).
 */
class BazaarUpdateReminderPolicyTest {

    private val now = 1_000_000_000_000L

    @Test
    fun `no update state means no reminder`() {
        assertFalse(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NO_NEW_VERSION, "", 0L, now
            )
        )
        assertFalse(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.UNKNOWN, "", 0L, now
            )
        )
    }

    @Test
    fun `available update never shown means reminder`() {
        assertTrue(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_AVAILABLE, "", 0L, now
            )
        )
    }

    @Test
    fun `available update shown once is not repeated within one day`() {
        val oneHourAgo = now - 60 * 60 * 1000L
        assertFalse(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_AVAILABLE,
                NewVersionState.NEW_VERSION_AVAILABLE.name,
                oneHourAgo,
                now
            )
        )
    }

    @Test
    fun `available update comes back after one full day`() {
        val oneDayPlusOneSec = now - (BazaarUpdaterManager.DAY_MS + 1000L)
        assertTrue(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_AVAILABLE,
                NewVersionState.NEW_VERSION_AVAILABLE.name,
                oneDayPlusOneSec,
                now
            )
        )
    }

    @Test
    fun `exactly one day elapsed is enough to re-remind`() {
        val exactlyOneDay = now - BazaarUpdaterManager.DAY_MS
        assertTrue(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_AVAILABLE,
                NewVersionState.NEW_VERSION_AVAILABLE.name,
                exactlyOneDay,
                now
            )
        )
    }

    @Test
    fun `download completion reminds immediately even if available was dismissed today`() {
        val oneHourAgo = now - 60 * 60 * 1000L
        assertTrue(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_DOWNLOADED,
                NewVersionState.NEW_VERSION_AVAILABLE.name,
                oneHourAgo,
                now
            )
        )
    }

    @Test
    fun `downloaded reminder shown once is not repeated within one day`() {
        val oneHourAgo = now - 60 * 60 * 1000L
        assertFalse(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_DOWNLOADED,
                NewVersionState.NEW_VERSION_DOWNLOADED.name,
                oneHourAgo,
                now
            )
        )
    }

    @Test
    fun `downloaded reminder comes back after one day`() {
        val yesterday = now - BazaarUpdaterManager.DAY_MS
        assertTrue(
            BazaarUpdaterManager.shouldShowUpdateReminder(
                NewVersionState.NEW_VERSION_DOWNLOADED,
                NewVersionState.NEW_VERSION_DOWNLOADED.name,
                yesterday,
                now
            )
        )
    }
}
