package com.wa.beastclient.ui.components

import com.wa.beastclient.core.service.OutboxStatus
import com.wa.beastclient.data.db.MessageEntity

/**
 * Photos and videos one person sends back to back are shown as one album grid, so a batch of
 * pictures doesn't fill the whole chat.
 *
 * Two messages share an album when WhatsApp tagged them with the same album (the sender picked
 * them together), or, when neither has a tag, when they came from the same person within
 * [MEDIA_ALBUM_FALLBACK_GAP_MS] of each other on the same day. A caption, a reply, view-once,
 * a deleted or a failed message always stays on its own, so nothing it says gets hidden.
 */
internal const val MEDIA_ALBUM_MIN_ITEMS = 2

/** Longest gap between two untagged photos that still counts as one send. */
internal const val MEDIA_ALBUM_FALLBACK_GAP_MS = 2L * 60L * 1000L

/** Can this message sit inside an album at all? */
internal fun isAlbumEligible(msg: MessageEntity): Boolean =
    (msg.msgType == "IMAGE" || msg.msgType == "VIDEO") &&
        !msg.isViewOnce &&
        !msg.isDeletedBySender &&
        msg.body.isBlank() &&
        msg.quotedId.isNullOrBlank() &&
        !msg.deliveryStatus.equals(OutboxStatus.FAILED, ignoreCase = true)

/** Who sent it, ignoring which of their devices ("123:4@s.whatsapp.net" is "123@s.whatsapp.net"). */
private fun albumSenderKey(msg: MessageEntity): String {
    if (msg.isFromMe) return ""
    val jid = msg.senderJid.trim()
    if (jid.isBlank()) return msg.senderName.trim()
    return jid.substringBefore('@').substringBefore(':') + "@" + jid.substringAfter('@', "")
}

/**
 * Whether [older] and [newer], next to each other in the chat, belong to the same album.
 * [sameDay] says whether both fall on the same calendar day (an untagged run never crosses a
 * date line).
 */
internal fun belongToSameAlbum(older: MessageEntity, newer: MessageEntity, sameDay: Boolean): Boolean {
    if (!isAlbumEligible(older) || !isAlbumEligible(newer)) return false
    if (older.chatJid != newer.chatJid) return false
    if (older.isFromMe != newer.isFromMe) return false
    if (albumSenderKey(older) != albumSenderKey(newer)) return false
    if (older.isForwarded != newer.isForwarded) return false
    val olderTag = older.albumParentId
    val newerTag = newer.albumParentId
    // WhatsApp said which album each belongs to: trust it, even if the upload was slow.
    if (olderTag.isNotBlank() || newerTag.isNotBlank()) return olderTag == newerTag
    if (!sameDay) return false
    return kotlin.math.abs(newer.timestamp - older.timestamp) <= MEDIA_ALBUM_FALLBACK_GAP_MS
}

/** What a chat row does about albums. */
internal sealed interface AlbumRole {
    /** A normal message. */
    data object None : AlbumRole

    /** Part of an album drawn by an older row; this row draws nothing. */
    data object Folded : AlbumRole

    /**
     * The oldest message of an album; its row draws the whole grid. The oldest one is the anchor
     * so the grid keeps its row (and doesn't fade in again) as more photos of it arrive.
     * @param newestFirst every message of the album, newest first (this one last)
     * @param newestIndex list index of the album's newest message
     */
    data class Anchor(val newestFirst: List<MessageEntity>, val newestIndex: Int) : AlbumRole
}

/**
 * The album role of the row at [index] in a newest-first list (index 0 is the newest message,
 * higher indices are older). [peek] returns null for a row that isn't loaded yet; [skip] marks
 * rows that are never drawn (they don't break a run). [sameDay] compares two timestamps.
 */
internal fun resolveAlbumRole(
    index: Int,
    count: Int,
    peek: (Int) -> MessageEntity?,
    skip: (MessageEntity) -> Boolean,
    sameDay: (Long, Long) -> Boolean
): AlbumRole {
    val msg = peek(index) ?: return AlbumRole.None
    if (!isAlbumEligible(msg)) return AlbumRole.None

    // An older neighbour in the same album draws this one.
    var olderIdx = index + 1
    while (olderIdx < count) {
        val older = peek(olderIdx) ?: break
        // A repeated row (the same message twice in the list) is drawn once, by its first copy.
        if (!skip(older) && older.id != msg.id) {
            if (belongToSameAlbum(older, msg, sameDay(older.timestamp, msg.timestamp))) return AlbumRole.Folded
            break
        }
        olderIdx++
    }

    // This is the oldest of its run: gather the newer ones that join it.
    val members = ArrayList<MessageEntity>(4)
    members += msg
    var newestIndex = index
    var current = msg
    var newerIdx = index - 1
    while (newerIdx >= 0) {
        val newer = peek(newerIdx) ?: break
        if (!skip(newer) && members.none { it.id == newer.id }) {
            if (!belongToSameAlbum(current, newer, sameDay(current.timestamp, newer.timestamp))) break
            members += newer
            newestIndex = newerIdx
            current = newer
        }
        newerIdx--
    }
    if (members.size < MEDIA_ALBUM_MIN_ITEMS) return AlbumRole.None
    members.reverse()
    return AlbumRole.Anchor(members, newestIndex)
}

/**
 * The receipt an album shows: the least far along of its messages, so the album only reads
 * "read" once every photo in it was read.
 */
internal fun albumDeliveryStatus(items: List<MessageEntity>): String =
    items.minByOrNull { receiptLevelOf(it.deliveryStatus).ordinal }?.deliveryStatus.orEmpty()
