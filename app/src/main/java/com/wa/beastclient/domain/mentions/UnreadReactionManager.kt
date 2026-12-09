package com.wa.beastclient.domain.mentions

import android.content.Context
import android.content.SharedPreferences
import com.wa.beastclient.domain.accounts.AccountManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class UnreadReactionEntry(
    val messageId: String,
    val reactorJid: String,
    val emoji: String,
    val timestamp: Long
)

/**
 * Tracks reactions other people put on your own messages that you haven't seen yet, per chat.
 * The chat list shows a small badge for them until you open the chat. Saved per account so the
 * badge survives a restart. Everything here stays on the phone: no extra WhatsApp traffic.
 */
object UnreadReactionManager {
    private const val PREFS_NAME = "wupp_unread_reactions"
    private const val MAX_REACTIONS_PER_CHAT = 30
    private const val SEP = '\t'

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _unreadReactionsByChat = MutableStateFlow<Map<String, List<UnreadReactionEntry>>>(emptyMap())
    val unreadReactionsByChat: StateFlow<Map<String, List<UnreadReactionEntry>>> = _unreadReactionsByChat.asStateFlow()

    /** Only live reactions from someone else, on a message you sent, in a normal chat count. */
    fun shouldTrack(chatJid: String, reactionIsFromMe: Boolean, targetIsFromMe: Boolean): Boolean {
        if (reactionIsFromMe || !targetIsFromMe) return false
        val chat = chatJid.trim()
        if (chat.isEmpty()) return false
        return !chat.endsWith("@newsletter", ignoreCase = true) &&
            !chat.endsWith("@broadcast", ignoreCase = true)
    }

    @Synchronized
    fun init(context: Context) {
        if (prefs == null) {
            prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }
        reloadForActiveAccount()
    }

    @Synchronized
    fun reloadForActiveAccount() {
        val sp = prefs ?: return
        val prefix = accountPrefix()
        val loaded = LinkedHashMap<String, List<UnreadReactionEntry>>()
        for ((key, value) in sp.all) {
            if (key.startsWith(prefix) && value is String && value.isNotBlank()) {
                val chatJid = key.removePrefix(prefix)
                val entries = decodeEntries(value)
                if (chatJid.isNotBlank() && entries.isNotEmpty()) loaded[chatJid] = entries
            }
        }
        _unreadReactionsByChat.value = loaded
    }

    /**
     * One reaction per person per message, like WhatsApp: a new emoji replaces the old one,
     * and an empty emoji (the reaction was taken back) removes it.
     */
    @Synchronized
    fun recordReaction(chatJid: String, messageId: String, reactorJid: String, emoji: String, timestamp: Long) {
        val chat = chatJid.trim()
        val id = messageId.trim()
        val reactor = reactorJid.trim()
        if (chat.isEmpty() || id.isEmpty()) return
        val existing = _unreadReactionsByChat.value[chat].orEmpty()
        val others = existing.filterNot { it.messageId == id && it.reactorJid == reactor }
        val cleanEmoji = emoji.replace(SEP, ' ').replace("\n", "").trim()
        val updated = if (cleanEmoji.isEmpty()) {
            others
        } else {
            (others + UnreadReactionEntry(id, reactor, cleanEmoji, timestamp))
                .sortedWith(compareBy<UnreadReactionEntry> { it.timestamp }.thenBy { it.messageId })
                .takeLast(MAX_REACTIONS_PER_CHAT)
        }
        if (updated != existing) commitChatEntries(chat, updated)
    }

    @Synchronized
    fun removeReactionsForMessage(chatJid: String, messageId: String) {
        val chat = chatJid.trim()
        val existing = _unreadReactionsByChat.value[chat] ?: return
        val filtered = existing.filterNot { it.messageId == messageId.trim() }
        if (filtered.size != existing.size) commitChatEntries(chat, filtered)
    }

    /** Drops reactions that came in before [upToTimestamp], for when the chat was read elsewhere. */
    @Synchronized
    fun clearUpTo(chatJid: String, upToTimestamp: Long) {
        val chat = chatJid.trim()
        if (upToTimestamp <= 0L) return
        val existing = _unreadReactionsByChat.value[chat] ?: return
        val filtered = existing.filter { it.timestamp > upToTimestamp }
        if (filtered.size != existing.size) commitChatEntries(chat, filtered)
    }

    @Synchronized
    fun clearChat(chatJid: String) {
        val chat = chatJid.trim()
        if (!_unreadReactionsByChat.value.containsKey(chat)) return
        commitChatEntries(chat, emptyList())
    }

    fun getUnreadReactions(chatJid: String): List<UnreadReactionEntry> =
        _unreadReactionsByChat.value[chatJid.trim()].orEmpty()

    @Synchronized
    internal fun resetForTest() {
        prefs = null
        _unreadReactionsByChat.value = emptyMap()
    }

    private fun commitChatEntries(chatJid: String, entries: List<UnreadReactionEntry>) {
        val next = _unreadReactionsByChat.value.toMutableMap()
        if (entries.isEmpty()) next.remove(chatJid) else next[chatJid] = entries
        _unreadReactionsByChat.value = next

        prefs?.edit()?.apply {
            if (entries.isEmpty()) remove(storageKey(chatJid)) else putString(storageKey(chatJid), encodeEntries(entries))
            apply()
        }
    }

    internal fun encodeEntries(entries: List<UnreadReactionEntry>): String =
        entries.joinToString("\n") { e ->
            listOf(e.timestamp.toString(), e.messageId, e.reactorJid, e.emoji)
                .joinToString(SEP.toString()) { it.replace(SEP, ' ').replace("\n", "").replace("\r", "") }
        }

    internal fun decodeEntries(raw: String): List<UnreadReactionEntry> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split(SEP, limit = 4)
                if (parts.size < 4) return@mapNotNull null
                val ts = parts[0].trim().toLongOrNull() ?: return@mapNotNull null
                val id = parts[1].trim()
                val emoji = parts[3].trim()
                if (id.isEmpty() || emoji.isEmpty()) null else UnreadReactionEntry(id, parts[2].trim(), emoji, ts)
            }
            .distinctBy { it.messageId to it.reactorJid }
            .sortedWith(compareBy<UnreadReactionEntry> { it.timestamp }.thenBy { it.messageId })
            .toList()
    }

    private fun accountPrefix(): String = "${AccountManager.activeAccountId.value}::"

    private fun storageKey(chatJid: String): String = "${accountPrefix()}$chatJid"
}
