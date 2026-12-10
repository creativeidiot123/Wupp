package com.wa.beastclient.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import com.wa.beastclient.ui.theme.WuppRadius

/** The four corner sizes of a bubble, start/end following the layout direction. */
data class BubbleCorners(val topStart: Dp, val topEnd: Dp, val bottomEnd: Dp, val bottomStart: Dp) {
    fun toShape(): RoundedCornerShape =
        RoundedCornerShape(topStart = topStart, topEnd = topEnd, bottomEnd = bottomEnd, bottomStart = bottomStart)
}

/** Joined corners stay on the sender's side of a run of messages. */
fun expressiveBubbleCorners(
    isFromMe: Boolean,
    isFirstInCluster: Boolean,
    isLastInCluster: Boolean
): BubbleCorners {
    val outer = WuppRadius.XLarge
    val senderTop = if (isFirstInCluster) outer else WuppRadius.XSmall
    val senderBottom = if (isLastInCluster) outer else WuppRadius.XSmall
    return if (isFromMe) {
        BubbleCorners(topStart = outer, topEnd = senderTop, bottomEnd = senderBottom, bottomStart = outer)
    } else {
        BubbleCorners(topStart = senderTop, topEnd = outer, bottomEnd = outer, bottomStart = senderBottom)
    }
}

/**
 * Shape for a photo or video set inside a bubble with an even [inset] all round: each corner is
 * the bubble's corner minus the inset, so the gap stays the same width along the curve. A side
 * with other content next to it (a name or reply above, a caption below) gets small inner corners.
 */
fun insetMediaShape(
    bubble: BubbleCorners,
    inset: Dp,
    contentAbove: Boolean,
    contentBelow: Boolean,
    innerCorner: Dp = WuppRadius.Small
): RoundedCornerShape {
    fun shrink(corner: Dp) = (corner - inset).coerceAtLeast(innerCorner)
    return RoundedCornerShape(
        topStart = if (contentAbove) innerCorner else shrink(bubble.topStart),
        topEnd = if (contentAbove) innerCorner else shrink(bubble.topEnd),
        bottomEnd = if (contentBelow) innerCorner else shrink(bubble.bottomEnd),
        bottomStart = if (contentBelow) innerCorner else shrink(bubble.bottomStart)
    )
}
