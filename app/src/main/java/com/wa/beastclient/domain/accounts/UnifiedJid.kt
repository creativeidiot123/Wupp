package com.wa.beastclient.domain.accounts

/**
 * Chat ids in the unified inbox.
 *
 * A chat of another account is listed with its JID tagged with that account
 * (`acct~<accountId>~<jid>`). Both accounts can have the same chat (a shared contact or group),
 * so the tag keeps the rows apart, and it makes sure nothing in this process mistakes the row for
 * one of its own chats: actions on it go to that account's process instead. The tag keeps the
 * JID's `@server` ending, so group/channel checks on the id still work.
 */
object UnifiedJid {
    private const val PREFIX = "acct~"
    private const val SEP = '~'

    fun encode(accountId: String, jid: String): String = "$PREFIX$accountId$SEP$jid"

    fun isForeign(jid: String): Boolean = jid.startsWith(PREFIX)

    /** (accountId, real jid) for a tagged id, or null for a chat of this process's account. */
    fun decode(jid: String): Pair<String, String>? {
        if (!jid.startsWith(PREFIX)) return null
        val rest = jid.substring(PREFIX.length)
        val cut = rest.indexOf(SEP)
        if (cut <= 0 || cut == rest.length - 1) return null
        return rest.substring(0, cut) to rest.substring(cut + 1)
    }

    fun accountOf(jid: String): String? = decode(jid)?.first

    fun realJid(jid: String): String = decode(jid)?.second ?: jid
}
