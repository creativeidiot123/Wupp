package com.wa.beastclient.ui.components

import com.wa.beastclient.data.db.MessageEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MediaAlbumsTest {

    private val chat = "c@s.whatsapp.net"
    private val alice = "alice@s.whatsapp.net"
    private val bob = "bob@s.whatsapp.net"

    private fun photo(
        id: String,
        ts: Long,
        sender: String = alice,
        fromMe: Boolean = false,
        album: String = "",
        type: String = "IMAGE",
        caption: String = "",
        status: String = "DELIVERED"
    ) = MessageEntity(
        id = id,
        chatJid = chat,
        senderJid = sender,
        isFromMe = fromMe,
        timestamp = ts,
        msgType = type,
        body = caption,
        albumParentId = album,
        deliveryStatus = status
    )

    private fun text(id: String, ts: Long) = MessageEntity(id = id, chatJid = chat, senderJid = alice, timestamp = ts, body = "hi")

    /** [newestFirst] as the chat list holds it. */
    private fun roles(newestFirst: List<MessageEntity?>): List<AlbumRole> = newestFirst.indices.map { i ->
        resolveAlbumRole(
            index = i,
            count = newestFirst.size,
            peek = { newestFirst[it] },
            skip = { it.msgType == "UNKNOWN" },
            sameDay = { _, _ -> true }
        )
    }

    @Test
    fun untaggedPhotosSentCloseTogetherBecomeOneAlbum() {
        val list = listOf(photo("p3", 3_000), photo("p2", 2_000), photo("p1", 1_000))
        val r = roles(list)
        // The oldest row draws the album, so it keeps its row as newer photos arrive.
        val anchor = r[2] as AlbumRole.Anchor
        assertEquals(listOf("p3", "p2", "p1"), anchor.newestFirst.map { it.id })
        assertEquals(0, anchor.newestIndex)
        assertEquals(AlbumRole.Folded, r[0])
        assertEquals(AlbumRole.Folded, r[1])
    }

    @Test
    fun aNewPhotoJoiningAnAlbumKeepsTheSameAnchorRow() {
        val before = roles(listOf(photo("p2", 2_000), photo("p1", 1_000)))
        val after = roles(listOf(photo("p3", 3_000), photo("p2", 2_000), photo("p1", 1_000)))
        assertEquals("p1", ((before[1] as AlbumRole.Anchor).newestFirst.last().id))
        assertEquals("p1", ((after[2] as AlbumRole.Anchor).newestFirst.last().id))
    }

    @Test
    fun aSinglePhotoStaysAlone() {
        assertEquals(listOf(AlbumRole.None, AlbumRole.None), roles(listOf(photo("p1", 1_000), text("t", 500))))
    }

    @Test
    fun aLongGapSplitsUntaggedPhotos() {
        val gap = MEDIA_ALBUM_FALLBACK_GAP_MS + 1
        val r = roles(listOf(photo("p2", gap + 1_000), photo("p1", 1_000)))
        assertEquals(listOf(AlbumRole.None, AlbumRole.None), r)
    }

    @Test
    fun theAlbumTagWinsOverTime() {
        val late = 10 * MEDIA_ALBUM_FALLBACK_GAP_MS
        // Same tag minutes apart: one album. Different tags seconds apart: two singles.
        assertTrue(roles(listOf(photo("p2", late, album = "A"), photo("p1", 0, album = "A")))[1] is AlbumRole.Anchor)
        assertEquals(
            listOf(AlbumRole.None, AlbumRole.None),
            roles(listOf(photo("p2", 1_001, album = "B"), photo("p1", 1_000, album = "A")))
        )
        // A tagged and an untagged photo were separate sends.
        assertEquals(
            listOf(AlbumRole.None, AlbumRole.None),
            roles(listOf(photo("p2", 1_001), photo("p1", 1_000, album = "A")))
        )
    }

    @Test
    fun differentSendersNeverShareAnAlbum() {
        val r = roles(listOf(photo("p2", 1_001, sender = bob), photo("p1", 1_000)))
        assertEquals(listOf(AlbumRole.None, AlbumRole.None), r)
        val mine = roles(listOf(photo("p2", 1_001, fromMe = true), photo("p1", 1_000)))
        assertEquals(listOf(AlbumRole.None, AlbumRole.None), mine)
    }

    @Test
    fun captionsRepliesAndOtherTypesBreakTheRun() {
        val r = roles(listOf(photo("p3", 3_000), photo("p2", 2_000, caption = "look"), photo("p1", 1_000)))
        assertEquals(listOf(AlbumRole.None, AlbumRole.None, AlbumRole.None), r)
        assertFalse(isAlbumEligible(photo("g", 1, type = "GIF")))
        assertFalse(isAlbumEligible(photo("f", 1, status = "FAILED")))
        assertFalse(isAlbumEligible(photo("q", 1).copy(quotedId = "x")))
        assertFalse(isAlbumEligible(photo("v", 1).copy(isViewOnce = true)))
    }

    @Test
    fun hiddenRowsInsideARunDoNotSplitIt() {
        val albumParent = MessageEntity(id = "a", chatJid = chat, senderJid = alice, timestamp = 999, msgType = "UNKNOWN")
        val r = roles(listOf(photo("p2", 2_000, album = "a"), albumParent, photo("p1", 1_000, album = "a")))
        val anchor = r[2] as AlbumRole.Anchor
        assertEquals(listOf("p2", "p1"), anchor.newestFirst.map { it.id })
        assertEquals(0, anchor.newestIndex)
        assertEquals(AlbumRole.Folded, r[0])
    }

    @Test
    fun anUnloadedRowStopsTheAlbumAtWhatIsLoaded() {
        val r = roles(listOf(photo("p3", 3_000), photo("p2", 2_000), null, photo("p0", 500)))
        assertEquals(listOf("p3", "p2"), (r[1] as AlbumRole.Anchor).newestFirst.map { it.id })
        assertEquals(AlbumRole.Folded, r[0])
    }

    @Test
    fun theSameSenderOnAnotherDeviceStillCounts() {
        val r = roles(listOf(photo("p2", 2_000, sender = "alice:3@s.whatsapp.net"), photo("p1", 1_000)))
        assertTrue(r[1] is AlbumRole.Anchor)
    }

    @Test
    fun theDateLineSplitsUntaggedPhotos() {
        val list = listOf(photo("p2", 2_000), photo("p1", 1_000))
        val r = list.indices.map { i ->
            resolveAlbumRole(i, list.size, { list[it] }, { false }, sameDay = { _, _ -> false })
        }
        assertEquals(listOf(AlbumRole.None, AlbumRole.None), r)
    }

    @Test
    fun theAlbumReadsReadOnlyWhenEveryPhotoWasRead() {
        val items = listOf(photo("a", 2, status = "READ"), photo("b", 1, status = "DELIVERED"))
        assertEquals("DELIVERED", albumDeliveryStatus(items))
        assertEquals("READ", albumDeliveryStatus(items.map { it.copy(deliveryStatus = "READ") }))
    }
}
