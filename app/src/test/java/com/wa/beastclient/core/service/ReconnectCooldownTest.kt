package com.wa.beastclient.core.service

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReconnectCooldownTest {
    @get:Rule val files = TemporaryFolder()

    @Test
    fun restoredSecondsAreNotRoundedUpToAnotherThirtySeconds() {
        assertEquals(7_500L, reconnectDeadlineMs(500L, 7L))
        assertEquals(180_500L, reconnectDeadlineMs(500L, -1L))
        assertTrue(reconnectDeadlineMs(500L, Long.MAX_VALUE) > 500L)
    }

    @Test
    fun cancellationPreservesCredentialsAndStartupWaitsForTheRemainingTime() = runTest {
        val directory = files.newFolder()
        val db = directory.resolve("wa_rust.db").apply { createNewFile() }
        val first = launch {
            finishPendingLogout(directory) { 180_000L }
        }
        yield()
        first.cancelAndJoin()
        assertTrue(db.exists())

        var checks = 0
        finishPendingLogout(directory) { path ->
            assertEquals(directory.absolutePath, path)
            assertTrue(db.exists())
            checks++
            when (checks) {
                1 -> 7_000L
                2 -> 2_000L
                else -> 0L
            }
        }
        assertEquals(9_000L, testScheduler.currentTime)
        assertEquals(3, checks)
        assertFalse(directory.exists())
    }

    @Test
    fun completedFailureIsNotRetried() = runTest {
        val directory = files.newFolder()
        var attempts = 0
        finishPendingLogout(directory) {
            attempts++
            -1L
        }
        assertEquals(1, attempts)
        assertFalse(directory.exists())
    }
}
