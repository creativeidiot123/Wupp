package com.wa.beastclient.domain.mentions

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UnreadReactionManagerTest {

    private val dm = "15559990000@s.whatsapp.net"
    private val alice = "15551110000@s.whatsapp.net"
    private val bob = "15552220000@s.whatsapp.net"

    @Before
    fun setUp() = UnreadReactionManager.resetForTest()

    @After
    fun tearDown() = UnreadReactionManager.resetForTest()

    @Test
    fun onlyTracksOthersReactingToMyMessagesInNormalChats() {
        assertTrue(UnreadReactionManager.shouldTrack(dm, reactionIsFromMe = false, targetIsFromMe = true))
        assertFalse(UnreadReactionManager.shouldTrack(dm, reactionIsFromMe = true, targetIsFromMe = true))
        assertFalse(UnreadReactionManager.shouldTrack(dm, reactionIsFromMe = false, targetIsFromMe = false))
        assertFalse(UnreadReactionManager.shouldTrack("123@newsletter", reactionIsFromMe = false, targetIsFromMe = true))
        assertFalse(UnreadReactionManager.shouldTrack("status@broadcast", reactionIsFromMe = false, targetIsFromMe = true))
    }

    @Test
    fun oneReactionPerPersonAndTakingItBackRemovesIt() {
        UnreadReactionManager.recordReaction(dm, "m1", alice, "❤️", 1000L)
        UnreadReactionManager.recordReaction(dm, "m1", alice, "😂", 2000L)
        UnreadReactionManager.recordReaction(dm, "m1", bob, "👍", 1500L)
        assertEquals(listOf("👍", "😂"), UnreadReactionManager.getUnreadReactions(dm).map { it.emoji })

        UnreadReactionManager.recordReaction(dm, "m1", alice, "", 3000L)
        UnreadReactionManager.recordReaction(dm, "m1", bob, "", 3000L)
        assertTrue(UnreadReactionManager.getUnreadReactions(dm).isEmpty())
        assertFalse(UnreadReactionManager.unreadReactionsByChat.value.containsKey(dm))
    }

    @Test
    fun clearsByChatByMessageAndByTime() {
        UnreadReactionManager.recordReaction(dm, "m1", alice, "❤️", 1000L)
        UnreadReactionManager.recordReaction(dm, "m2", alice, "❤️", 2000L)
        UnreadReactionManager.recordReaction(dm, "m3", bob, "🔥", 3000L)

        UnreadReactionManager.removeReactionsForMessage(dm, "m2")
        assertEquals(listOf("m1", "m3"), UnreadReactionManager.getUnreadReactions(dm).map { it.messageId })

        UnreadReactionManager.clearUpTo(dm, 1000L)
        assertEquals(listOf("m3"), UnreadReactionManager.getUnreadReactions(dm).map { it.messageId })

        UnreadReactionManager.clearChat(dm)
        assertTrue(UnreadReactionManager.getUnreadReactions(dm).isEmpty())
    }

    @Test
    fun encodeAndDecodeRoundTripAndSkipBadLines() {
        val entries = listOf(
            UnreadReactionEntry("3EB0A", alice, "❤️", 1000L),
            UnreadReactionEntry("3EB0B", bob, "👍🏽", 2000L)
        )
        val encoded = UnreadReactionManager.encodeEntries(entries)
        assertEquals(entries, UnreadReactionManager.decodeEntries(encoded))
        assertEquals(entries, UnreadReactionManager.decodeEntries("junk\n$encoded\nnot-a-ts\tx\ty\tz"))
    }
}
