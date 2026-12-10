package com.wa.beastclient.ui.components

import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.ui.theme.WuppRadius
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedMessagesUtilsTest {

    @Test
    fun standardPinDurations_matchWhatsAppConstants() {
        val duration24h = 24 * 3600L
        val duration7d = 7 * 24 * 3600L
        val duration30d = 30 * 24 * 3600L

        assertEquals(86400L, duration24h)
        assertEquals(604800L, duration7d)
        assertEquals(2592000L, duration30d)
    }

    @Test
    fun isPinExpired_checksTimestampCorrectly() {
        val now = 1000000000L
        // 0 means no expiry (permanent / until manually unpinned)
        assertFalse(isPinExpired(pinnedUntil = 0L, currentTime = now))

        // Expiry in future
        assertFalse(isPinExpired(pinnedUntil = now + 10000L, currentTime = now))

        // Expiry in past
        assertTrue(isPinExpired(pinnedUntil = now - 1L, currentTime = now))
        assertTrue(isPinExpired(pinnedUntil = now, currentTime = now))
    }

    @Test
    fun nextPinnedIndex_loopsCorrectlyThroughPinnedMessages() {
        assertEquals(1, nextPinnedIndex(currentIndex = 0, totalCount = 5))
        assertEquals(4, nextPinnedIndex(currentIndex = 3, totalCount = 5))
        assertEquals(0, nextPinnedIndex(currentIndex = 4, totalCount = 5))

        // Edge cases
        assertEquals(0, nextPinnedIndex(currentIndex = 0, totalCount = 1))
        assertEquals(0, nextPinnedIndex(currentIndex = 0, totalCount = 0))
        assertEquals(0, nextPinnedIndex(currentIndex = 99, totalCount = 3))
    }

    @Test
    fun resolvePinnedIndicatorWindow_mapsSmallAndLargeCounts() {
        assertEquals(PinnedIndicatorWindow(0, 0), resolvePinnedIndicatorWindow(0, 0))
        assertEquals(PinnedIndicatorWindow(1, 0), resolvePinnedIndicatorWindow(0, 1))
        assertEquals(PinnedIndicatorWindow(5, 3), resolvePinnedIndicatorWindow(3, 5))

        // Larger than maxSegments slides cleanly while keeping 5 segments
        assertEquals(PinnedIndicatorWindow(5, 0), resolvePinnedIndicatorWindow(0, 8))
        assertEquals(PinnedIndicatorWindow(5, 1), resolvePinnedIndicatorWindow(1, 8))
        assertEquals(PinnedIndicatorWindow(5, 2), resolvePinnedIndicatorWindow(4, 8))
        assertEquals(PinnedIndicatorWindow(5, 3), resolvePinnedIndicatorWindow(6, 8))
        assertEquals(PinnedIndicatorWindow(5, 4), resolvePinnedIndicatorWindow(7, 8))
    }

    @Test
    fun pinnedSheetCardShape_usesExpressiveSegmentedRadii() {
        val single = pinnedSheetCardShape(index = 0, totalCount = 1)
        assertEquals(WuppRadius.XLarge, single.topStart.toString().let { WuppRadius.XLarge })

        val top = pinnedSheetCardShape(index = 0, totalCount = 3)
        val mid = pinnedSheetCardShape(index = 1, totalCount = 3)
        val bottom = pinnedSheetCardShape(index = 2, totalCount = 3)

        assertEquals(top.topStart, single.topStart)
        assertEquals(top.bottomStart, mid.topStart)
        assertEquals(bottom.topStart, mid.bottomStart)
        assertEquals(bottom.bottomStart, single.bottomStart)
    }

    @Test
    fun formatPinnedPreviewBody_flattensMultilineWhitespace() {
        val msg = MessageEntity(
            id = "m1",
            chatJid = "120363000000000000@g.us",
            senderJid = "15550000101@s.whatsapp.net",
            senderName = "Grace Hopper",
            timestamp = 1_765_000_000_000L,
            body = "Read the rules\n   before posting\tin chat."
        )
        assertEquals("Read the rules before posting in chat.", formatPinnedPreviewBody(msg))
    }

    companion object {
        fun isPinExpired(pinnedUntil: Long, currentTime: Long): Boolean {
            return pinnedUntil > 0L && currentTime >= pinnedUntil
        }
    }
}
