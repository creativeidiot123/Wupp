package com.wa.beastclient.domain.storage

import com.wa.beastclient.data.db.MessageMediaRef
import org.junit.Assert.assertEquals
import org.junit.Test

/** "Keep media": which received photos and videos get cleared, and which never do. */
class ExpiredMediaCleanupTest {

    private val day = 86_400_000L
    private val now = 100 * day
    private val alice = "111@s.whatsapp.net"
    private val group = "222@g.us"

    private fun ref(
        id: String,
        chat: String = alice,
        type: String = "IMAGE",
        fromMe: Boolean = false,
        viewOnce: Boolean = false,
        deletedBySender: Boolean = false,
        path: String = "/v/$id"
    ) = MessageMediaRef(
        id = id,
        chatJid = chat,
        localMediaPath = path,
        isViewOnce = viewOnce,
        isDeletedBySender = deletedBySender,
        msgType = type,
        isFromMe = fromMe
    )

    /** Every file was last touched [ageDays] ago unless [ages] says otherwise. */
    private fun plan(
        refs: List<MessageMediaRef>,
        ageDays: Long = 10,
        ages: Map<String, Long> = emptyMap(),
        graceStart: Long = 0L,
        keepDays: (String) -> Int? = { 7 }
    ) = planExpiredMediaCleanup(
        refs = refs,
        nowMs = now,
        graceStartMs = graceStart,
        keepMsFor = { jid -> keepDays(jid)?.let { it * day } },
        lastTouchedMs = { path -> now - (ages[path] ?: ageDays) * day }
    )

    @Test
    fun oldReceivedPhotosAndVideosGo() {
        val p = plan(listOf(ref("img"), ref("vid", type = "VIDEO"), ref("gif", type = "GIF")))
        assertEquals(listOf("img", "vid", "gif"), p.messageIds)
    }

    @Test
    fun recentOrRecentlyOpenedMediaStays() {
        val p = plan(listOf(ref("old"), ref("new")), ages = mapOf("/v/old" to 8L, "/v/new" to 3L))
        assertEquals(listOf("old"), p.messageIds)
    }

    @Test
    fun sentStickersVoiceNotesAndDocumentsStay() {
        val p = plan(
            listOf(
                ref("mine", fromMe = true),
                ref("sticker", type = "STICKER"),
                ref("voice", type = "PTT"),
                ref("doc", type = "DOCUMENT"),
                ref("img")
            )
        )
        assertEquals(listOf("img"), p.messageIds)
    }

    @Test
    fun viewOnceStatusesAndSenderDeletedMediaStay() {
        val p = plan(
            listOf(
                ref("vo", viewOnce = true),
                ref("st", chat = "status@broadcast"),
                ref("gone", deletedBySender = true),
                ref("img")
            )
        )
        assertEquals(listOf("img"), p.messageIds)
    }

    @Test
    fun eachChatUsesItsOwnTime() {
        // Alice keeps 2 days, the group keeps forever, everyone else follows 7 days.
        val p = plan(
            listOf(ref("a", chat = alice), ref("g", chat = group), ref("o", chat = "333@s.whatsapp.net")),
            ageDays = 3,
            keepDays = { jid ->
                when (jid) {
                    alice -> 2
                    group -> null
                    else -> 7
                }
            }
        )
        assertEquals(listOf("a"), p.messageIds)
    }

    @Test
    fun backlogGetsAFullPeriodAfterTurningOn() {
        // Files are a month old, but Keep media only started 3 days ago.
        val p = plan(listOf(ref("img")), ageDays = 30, graceStart = now - 3 * day)
        assertEquals(emptyList<String>(), p.messageIds)
        val later = plan(listOf(ref("img")), ageDays = 30, graceStart = now - 8 * day)
        assertEquals(listOf("img"), later.messageIds)
    }

    @Test
    fun savedMediaIsNeverCleared() {
        val p = planExpiredMediaCleanup(
            refs = listOf(ref("saved"), ref("junk")),
            nowMs = now,
            graceStartMs = 0L,
            keepMsFor = { 2 * day },
            lastTouchedMs = { now - 50 * day },
            keptIds = setOf("saved")
        )
        assertEquals(listOf("junk"), p.messageIds)
    }

    @Test
    fun oldPhotosAreNotAutoDownloadedAgain() {
        val week = 7 * day
        // Older than the chat's time: only on tap.
        assertEquals(true, isPastKeepMediaWindow("IMAGE", isFromMe = false, timestampMs = now - 8 * day, keepMs = week, nowMs = now))
        // New photo, Forever, own media, or a voice note: auto-download as before.
        assertEquals(false, isPastKeepMediaWindow("IMAGE", isFromMe = false, timestampMs = now - day, keepMs = week, nowMs = now))
        assertEquals(false, isPastKeepMediaWindow("IMAGE", isFromMe = false, timestampMs = now - 30 * day, keepMs = null, nowMs = now))
        assertEquals(false, isPastKeepMediaWindow("VIDEO", isFromMe = true, timestampMs = now - 30 * day, keepMs = week, nowMs = now))
        assertEquals(false, isPastKeepMediaWindow("PTT", isFromMe = false, timestampMs = now - 30 * day, keepMs = week, nowMs = now))
    }

    @Test
    fun missingFilesAreLeftAlone() {
        val p = planExpiredMediaCleanup(
            refs = listOf(ref("img")),
            nowMs = now,
            graceStartMs = 0L,
            keepMsFor = { 7 * day },
            lastTouchedMs = { 0L }
        )
        assertEquals(emptyList<String>(), p.messageIds)
    }

    @Test
    fun aFileStillUsedByAKeptMessageStays() {
        // Same photo forwarded into a chat that keeps media forever.
        val p = plan(
            listOf(ref("a", chat = alice, path = "/v/shared"), ref("g", chat = group, path = "/v/shared")),
            keepDays = { jid -> if (jid == group) null else 7 }
        )
        assertEquals(emptyList<String>(), p.messageIds)
    }
}
