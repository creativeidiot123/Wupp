package com.wa.beastclient.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatOpenHelpersTest {

    @Test
    fun emptyChatLeavesTheListAlone() {
        assertNull(initialOpenScrollTarget(hasUnreadDivider = false, dividerIndex = -1, unreadCount = 5, itemCount = 0))
    }

    @Test
    fun opensAtTheLoadedUnreadDivider() {
        assertEquals(12, initialOpenScrollTarget(hasUnreadDivider = true, dividerIndex = 12, unreadCount = 13, itemCount = 50))
    }

    @Test
    fun dividerNotLoadedYetWaitsForTheSlowerSearch() {
        assertNull(initialOpenScrollTarget(hasUnreadDivider = true, dividerIndex = -1, unreadCount = 80, itemCount = 50))
    }

    @Test
    fun withoutDividerScrollsUpToShowTheUnreadOnes() {
        assertEquals(4, initialOpenScrollTarget(hasUnreadDivider = false, dividerIndex = -1, unreadCount = 5, itemCount = 50))
        assertEquals(49, initialOpenScrollTarget(hasUnreadDivider = false, dividerIndex = -1, unreadCount = 500, itemCount = 50))
    }

    @Test
    fun oneOrNoUnreadOpensAtTheNewestMessage() {
        assertEquals(0, initialOpenScrollTarget(hasUnreadDivider = false, dividerIndex = -1, unreadCount = 1, itemCount = 50))
        assertEquals(0, initialOpenScrollTarget(hasUnreadDivider = false, dividerIndex = -1, unreadCount = 0, itemCount = 50))
    }

    @Test
    fun nearTheBottomIsForgottenFarUpIsKept() {
        // A few rows up: next open goes to the newest message.
        assertNull(readingSpotToRemember(firstIndex = 4, firstOffset = 0, firstKey = "msg-4", visibleRows = 9))
        assertNull(readingSpotToRemember(firstIndex = 14, firstOffset = 0, firstKey = "msg-14", visibleRows = 6))
        // About two screens up: remembered by message id, not row number.
        assertEquals(
            ChatReadingSpot("msg-40", 120),
            readingSpotToRemember(firstIndex = 40, firstOffset = 120, firstKey = "msg-40", visibleRows = 9)
        )
    }

    @Test
    fun rowWithoutAKeyIsNotRemembered() {
        assertNull(readingSpotToRemember(firstIndex = 40, firstOffset = 0, firstKey = null, visibleRows = 9))
    }

    @Test
    fun tallerScreensNeedMoreRowsToCountAsFarUp() {
        assertFalse(isFarUpInChat(firstIndex = 20, visibleRows = 12))
        assertTrue(isFarUpInChat(firstIndex = 24, visibleRows = 12))
        assertTrue(isFarUpInChat(firstIndex = 15, visibleRows = 3))
    }

    @Test
    fun unreadLineIsLiftedToJustUnderTheHeader() {
        // 2000px list, 200px under the header, 250px row: the row's start sits 1550px up.
        assertEquals(-1550, unreadLineStartOffset(viewportEnd = 2000, topPadding = 200, rowEstimatePx = 250))
        // Not measured yet: leave the row at the bottom, the measured pass fixes it.
        assertEquals(0, unreadLineStartOffset(viewportEnd = 0, topPadding = 200, rowEstimatePx = 250))
        // Row taller than the screen: never pushed down past the bottom.
        assertEquals(0, unreadLineStartOffset(viewportEnd = 600, topPadding = 200, rowEstimatePx = 900))
    }

    @Test
    fun avatarsShrinkButStayAtLeastTheTargetSize() {
        assertEquals(1, avatarSampleSize(320, 320))
        assertEquals(2, avatarSampleSize(640, 640))
        assertEquals(4, avatarSampleSize(1440, 1280))
        // Long thin picture: the short side decides, so it never ends up blurry.
        assertEquals(1, avatarSampleSize(2000, 400))
        assertEquals(1, avatarSampleSize(0, 0))
    }

    @Test
    fun avatarKeyChangesWithThePicture() {
        val a = avatarCacheKey("123@s.whatsapp.net", "/a.jpg")
        val b = avatarCacheKey("123@s.whatsapp.net", "/b.jpg")
        assertNotEquals(a, b)
        assertEquals("123@s.whatsapp.net|", avatarCacheKey("123@s.whatsapp.net", null))
    }
}
