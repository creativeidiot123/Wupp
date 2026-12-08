package com.wa.beastclient.ui.screens

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListState

/**
 * Where you were reading in a chat, kept only when you left it well above the newest messages.
 * [messageId] is the bottom message on screen and [offset] how far it was scrolled, so the spot
 * survives new messages arriving (row numbers shift, message ids don't). Held by MainViewModel.
 */
data class ChatReadingSpot(val messageId: String, val offset: Int)

/**
 * True when you're clearly reading older messages, not just a little above the newest ones:
 * the bottom row on screen is about two screens of messages up (and at least [MIN_ROWS_UP]).
 * Anything less and the chat reopens at the newest message.
 */
internal fun isFarUpInChat(firstIndex: Int, visibleRows: Int): Boolean =
    firstIndex >= maxOf(MIN_ROWS_UP, visibleRows * 2)

private const val MIN_ROWS_UP = 15

/**
 * The spot to remember when leaving a chat, or null to open at the newest message next time.
 * [firstKey] is the list key of the bottom row on screen. A key that isn't a message id simply
 * isn't found on reopen, and the chat opens at the bottom.
 */
internal fun readingSpotToRemember(
    firstIndex: Int,
    firstOffset: Int,
    firstKey: Any?,
    visibleRows: Int
): ChatReadingSpot? {
    if (!isFarUpInChat(firstIndex, visibleRows)) return null
    val id = firstKey as? String ?: return null
    return ChatReadingSpot(id, firstOffset)
}

/**
 * Scroll offset that lifts the unread line's row from the bottom of the screen up to just under
 * the header, before the row has been measured ([rowEstimatePx] stands in for its height). The
 * list is bottom-up, so a negative offset moves the row up. The list stops at the newest
 * message on its own, so a short run of unread messages simply opens at the bottom.
 */
internal fun unreadLineStartOffset(viewportEnd: Int, topPadding: Int, rowEstimatePx: Int): Int {
    if (viewportEnd <= 0) return 0
    return -(viewportEnd - topPadding - rowEstimatePx).coerceAtLeast(0)
}

/**
 * Opens the chat with the unread line near the top of the screen and the newest messages under
 * it, like WhatsApp. Before, the line was put at the very bottom, which hid the new messages
 * below the screen. When all unread messages fit, this is just the bottom of the chat.
 */
internal suspend fun LazyListState.scrollToUnreadLine(index: Int, rowEstimatePx: Int) {
    val before = layoutInfo
    scrollToItem(
        index,
        unreadLineStartOffset(before.viewportEndOffset, before.afterContentPadding, rowEstimatePx)
    )
    // The row is measured now: line its top up with the top of the message area exactly.
    val info = layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index >= index && it.size > 0 } ?: return
    val visibleTop = info.viewportEndOffset - info.afterContentPadding
    val gap = visibleTop - (row.offset + row.size)
    if (gap != 0) scrollBy(-gap.toFloat())
}
