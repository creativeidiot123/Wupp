package com.wa.beastclient.ui.motion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppMotionTest {

    @Test
    fun openingPageComesInAShortWayFromTheTrailingEdge() {
        // A tenth of the screen, not the full width. Left-to-right: from the right. Arabic: from the left.
        assertEquals(108, WuppMotion.forwardOffset(1080, isRtl = false))
        assertEquals(-108, WuppMotion.forwardOffset(1080, isRtl = true))
    }

    @Test
    fun pageUnderneathEasesBackTheOtherWay() {
        assertEquals(-108, WuppMotion.backwardOffset(1080, isRtl = false))
        assertEquals(108, WuppMotion.backwardOffset(1080, isRtl = true))
    }

    @Test
    fun fadeIsOverWithinTheFirstFewFrames() {
        // Fading a blurred page is expensive, so it must finish early in the move.
        assertTrue(WuppMotion.ENTER_FADE_DELAY_MS + WuppMotion.FADE_MS <= WuppMotion.SCREEN_MS / 3)
        assertTrue(WuppMotion.EXIT_FADE_DELAY_MS + WuppMotion.FADE_MS <= WuppMotion.SCREEN_MS / 3)
    }

    @Test
    fun pagesMoveWithoutOvershoot() {
        var t = 0f
        while (t <= 1f) {
            val v = WuppMotion.ScreenEasing.transform(t)
            assertTrue("eased value $v at $t", v in 0f..1.0001f)
            t += 0.05f
        }
    }

    @Test
    fun backPreviewFollowsTheGestureThenHolds() {
        assertEquals(0f, WuppMotion.backPreviewFraction(0f), 0f)
        assertEquals(0.5f, WuppMotion.backPreviewFraction(WuppMotion.BACK_PREVIEW_END / 2), 0.0001f)
        assertEquals(1f, WuppMotion.backPreviewFraction(WuppMotion.BACK_PREVIEW_END), 0.0001f)
        assertEquals(1f, WuppMotion.backPreviewFraction(1f), 0f)
    }

    @Test
    fun backPreviewLeansWithTheFinger() {
        assertEquals(1f, WuppMotion.backLeanDirection(WuppMotion.EDGE_LEFT), 0f)
        assertEquals(-1f, WuppMotion.backLeanDirection(WuppMotion.EDGE_RIGHT), 0f)
        assertEquals(0f, WuppMotion.backLeanDirection(2), 0f)
    }

    @Test
    fun backPreviewShrinksOnlyALittle() {
        assertTrue(WuppMotion.BACK_SCALE in 0.85f..0.95f)
        assertTrue(WuppMotion.BACK_LEAVE_SCALE < WuppMotion.BACK_SCALE)
        // The page only starts fading after the preview is complete, so it stays solid while held.
        assertTrue(WuppMotion.BACK_FADE_START > WuppMotion.BACK_PREVIEW_END)
    }
}
