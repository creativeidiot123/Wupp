package com.wa.beastclient.domain.storage

import com.wa.beastclient.data.db.MessageMediaRef

/** What "delete downloaded media" will clear (#464). */
internal data class DownloadedMediaCleanupPlan(
    /** Messages whose file goes; they show "tap to download" again afterwards. */
    val messageIds: List<String>,
    /** Files to remove from the phone. */
    val files: Set<String>
)

/**
 * Picks the downloaded chat media to remove, for one chat ([chatJid]) or every chat (null).
 * [include] narrows the choice further, for example to old files only.
 *
 * The messages stay, so a file can be downloaded again while WhatsApp still keeps it.
 * Left alone: view-once media (it can't be downloaded twice), media from messages the sender
 * deleted for everyone (WhatsApp no longer has it, so the copy here is the last one) and
 * statuses (their saved copies live in Media Vault). A file that another, untouched message also points to is
 * kept, together with every message that uses it, so nothing outside the choice changes.
 */
internal fun planDownloadedMediaCleanup(
    refs: List<MessageMediaRef>,
    chatJid: String?,
    include: (MessageMediaRef) -> Boolean = { true }
): DownloadedMediaCleanupPlan {
    val candidates = refs.filter { ref ->
        !ref.isViewOnce &&
            !ref.isDeletedBySender &&
            ref.chatJid != STATUS_BROADCAST_JID &&
            (chatJid == null || ref.chatJid == chatJid) &&
            include(ref)
    }
    val candidateIds = candidates.mapTo(HashSet()) { it.id }
    val pathsStillUsed = refs.asSequence()
        .filter { it.id !in candidateIds }
        .mapTo(HashSet()) { it.localMediaPath }
    val removable = candidates.filter { it.localMediaPath !in pathsStillUsed }
    return DownloadedMediaCleanupPlan(
        messageIds = removable.map { it.id },
        files = removable.mapTo(LinkedHashSet()) { it.localMediaPath }
    )
}

/**
 * Picks received photos and videos nobody has opened for longer than their chat's "Keep media"
 * time. [keepMsFor] gives that time per chat, or null to keep that chat's media forever.
 * Messages in [keptIds] (the user tapped Save on them) are never picked.
 * [lastTouchedMs] is when the file was downloaded or last opened (0 if it's missing).
 * Nothing counts as older than [graceStartMs], so turning this on never wipes a backlog at once.
 * Sent media, stickers, voice notes and documents are never picked.
 */
internal fun planExpiredMediaCleanup(
    refs: List<MessageMediaRef>,
    nowMs: Long,
    graceStartMs: Long,
    keepMsFor: (chatJid: String) -> Long?,
    lastTouchedMs: (path: String) -> Long,
    keptIds: Set<String> = emptySet()
): DownloadedMediaCleanupPlan = planDownloadedMediaCleanup(refs, chatJid = null) { ref ->
    if (ref.isFromMe || ref.id in keptIds || ref.msgType.uppercase() !in EXPIRING_TYPES) {
        return@planDownloadedMediaCleanup false
    }
    val keepMs = keepMsFor(ref.chatJid) ?: return@planDownloadedMediaCleanup false
    val touched = lastTouchedMs(ref.localMediaPath)
    touched > 0L && nowMs - maxOf(touched, graceStartMs) > keepMs
}

/**
 * True when a received photo or video is older than its chat's "Keep media" time ([keepMs], null
 * = forever). Such media is never downloaded automatically (opening the chat, scrolling past it),
 * only on tap; otherwise everything Keep media cleared would come straight back.
 */
internal fun isPastKeepMediaWindow(msgType: String, isFromMe: Boolean, timestampMs: Long, keepMs: Long?, nowMs: Long): Boolean =
    keepMs != null && !isFromMe && msgType.uppercase() in EXPIRING_TYPES && timestampMs > 0L && nowMs - timestampMs > keepMs

/** Photos, videos and GIFs. */
private val EXPIRING_TYPES = setOf("IMAGE", "VIDEO", "GIF")

private const val STATUS_BROADCAST_JID = "status@broadcast"
