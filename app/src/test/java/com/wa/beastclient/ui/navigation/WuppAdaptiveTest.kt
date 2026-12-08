package com.wa.beastclient.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class WuppAdaptiveTest {
    @Test
    fun listPaneTakesAboutFortyPercentWithinLimits() {
        // Small phone on its side: the list keeps a usable minimum.
        assertEquals(300f, WuppAdaptive.listPaneWidthDp(640f), 0.01f)
        // Typical phone on its side.
        assertEquals(800f * 0.42f, WuppAdaptive.listPaneWidthDp(800f), 0.01f)
        // Tablets: the list stops growing so the chat gets the room.
        assertEquals(400f, WuppAdaptive.listPaneWidthDp(1280f), 0.01f)
    }
}
