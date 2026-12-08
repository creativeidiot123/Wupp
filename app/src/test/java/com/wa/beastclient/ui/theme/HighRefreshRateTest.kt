package com.wa.beastclient.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HighRefreshRateTest {
    private val cur = DisplayModeInfo(1, 1080, 2400, 60f)

    @Test
    fun picksHighestRateAtSameResolution() {
        val modes = listOf(
            cur,
            DisplayModeInfo(2, 1080, 2400, 120f),
            DisplayModeInfo(3, 1080, 2400, 90f),
            DisplayModeInfo(4, 1440, 3200, 144f)
        )
        assertEquals(2, pickHighestRefreshMode(cur, modes)?.id)
    }

    @Test
    fun clearsStoredModeOnlyWhenSizeDiffers() {
        val modes = listOf(cur, DisplayModeInfo(4, 1440, 3200, 144f), DisplayModeInfo(2, 1080, 2400, 120f))
        assertEquals(true, shouldClearStoredMode(cur, 4, modes))
        assertEquals(false, shouldClearStoredMode(cur, 2, modes))
        assertEquals(false, shouldClearStoredMode(cur, 0, modes))
        assertEquals(true, shouldClearStoredMode(cur, 77, modes))
    }

    @Test
    fun scrollBoostUsesTopRateAtCurrentResolution() {
        val modes = listOf(
            cur,
            DisplayModeInfo(2, 1080, 2400, 120f),
            DisplayModeInfo(3, 1080, 2400, 90f),
            DisplayModeInfo(4, 1440, 3200, 144f)
        )
        assertEquals(120f, pickTopRefreshRate(cur, modes))
        // Already running at the top rate: still ask for it, so a "high" vote can't drop it to 90.
        val at120 = DisplayModeInfo(2, 1080, 2400, 120f)
        assertEquals(120f, pickTopRefreshRate(at120, modes))
    }

    @Test
    fun scrollBoostOffOnSixtyHertzScreens() {
        assertEquals(0f, pickTopRefreshRate(cur, listOf(cur)))
        assertEquals(0f, pickTopRefreshRate(cur, emptyList()))
    }

    @Test
    fun returnsNullWhenAlreadyBest() {
        assertNull(pickHighestRefreshMode(cur, listOf(cur, DisplayModeInfo(9, 720, 1600, 120f))))
        assertNull(pickHighestRefreshMode(cur, emptyList()))
    }
}
