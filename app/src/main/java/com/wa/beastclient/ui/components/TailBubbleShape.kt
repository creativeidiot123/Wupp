package com.wa.beastclient.ui.components

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wa.beastclient.ui.theme.WuppRadius

/**
 * Chat bubble with a small curved tail on the sender's side. The tail sits at the bottom
 * corner by default, or at the top corner when [tailOnTop] is set (#481).
 */
class TailBubbleShape(
    private val isFromMe: Boolean,
    private val showTail: Boolean,
    private val cornerRadiusDp: Int = 15,
    private val tailOnTop: Boolean = false
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density
    ): Outline {
        val maxR = minOf(size.width, size.height) / 2f
        val r = minOf(with(density) { cornerRadiusDp.coerceIn(4, 24).dp.toPx() }, maxR)
        if (!showTail) {
            return Outline.Rounded(
                RoundRect(
                    rect = Rect(0f, 0f, size.width, size.height),
                    cornerRadius = CornerRadius(r)
                )
            )
        }

        val tailW = with(density) { 5.5.dp.toPx() }
        val tailRise = with(density) { 11.dp.toPx() }.coerceAtMost(size.height * 0.55f)
        val w = size.width
        val h = size.height

        val path = Path().apply {
            if (tailOnTop && isFromMe) {
                // Square top corner with the tail running out from it, toward the sender's side.
                val bodyRight = (w - tailW).coerceAtLeast(r * 1.5f)
                moveTo(r, 0f)
                lineTo(w - 3.5f, 0f)
                quadraticTo(w + 0.5f, 0f, w - 1f, 1.5f)
                quadraticTo(bodyRight, 3f, bodyRight, tailRise)
                lineTo(bodyRight, h - r)
                quadraticTo(bodyRight, h, bodyRight - r, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                lineTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                close()
            } else if (tailOnTop) {
                val bodyLeft = tailW.coerceAtMost(w * 0.25f)
                moveTo(3.5f, 0f)
                lineTo(w - r, 0f)
                quadraticTo(w, 0f, w, r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(bodyLeft + r, h)
                quadraticTo(bodyLeft, h, bodyLeft, h - r)
                lineTo(bodyLeft, tailRise)
                quadraticTo(bodyLeft, 3f, 1f, 1.5f)
                quadraticTo(-0.5f, 0f, 3.5f, 0f)
                close()
            } else if (isFromMe) {
                val bodyRight = (w - tailW).coerceAtLeast(r * 1.5f)
                moveTo(r, 0f)
                lineTo(bodyRight - r, 0f)
                quadraticTo(bodyRight, 0f, bodyRight, r)
                lineTo(bodyRight, h - tailRise)
                quadraticTo(bodyRight, h - 3f, w - 1f, h - 1.5f)
                quadraticTo(w + 0.5f, h, w - 3.5f, h)
                lineTo(r, h)
                quadraticTo(0f, h, 0f, h - r)
                lineTo(0f, r)
                quadraticTo(0f, 0f, r, 0f)
                close()
            } else {
                val bodyLeft = tailW.coerceAtMost(w * 0.25f)
                moveTo(bodyLeft + r, 0f)
                lineTo(w - r, 0f)
                quadraticTo(w, 0f, w, r)
                lineTo(w, h - r)
                quadraticTo(w, h, w - r, h)
                lineTo(3.5f, h)
                quadraticTo(-0.5f, h, 1f, h - 1.5f)
                quadraticTo(bodyLeft, h - 3f, bodyLeft, h - tailRise)
                lineTo(bodyLeft, r)
                quadraticTo(bodyLeft, 0f, bodyLeft + r, 0f)
                close()
            }
        }
        return Outline.Generic(path)
    }
}

val ClusterInnerShape = RoundedCornerShape(WuppRadius.Large)

fun whatsAppClusterInnerShape(cornerRadiusDp: Int): RoundedCornerShape =
    RoundedCornerShape(cornerRadiusDp.coerceIn(4, 24).dp)

/**
 * Bubble outline for the chosen [WuppBubbleStyle]. [isFromMe] decides which side is the
 * sender's; first/last tell where the bubble sits in a run of messages from one person.
 */
fun styledBubbleShape(
    style: com.wa.beastclient.ui.theme.WuppBubbleStyle,
    isFromMe: Boolean,
    showTail: Boolean,
    isFirstInCluster: Boolean,
    isLastInCluster: Boolean,
    cornerRadiusDp: Int,
    tailOnTop: Boolean = false
): Shape {
    val classic = style == com.wa.beastclient.ui.theme.WuppBubbleStyle.AUTO ||
        style == com.wa.beastclient.ui.theme.WuppBubbleStyle.CLASSIC
    if (classic && showTail) return TailBubbleShape(isFromMe, true, cornerRadiusDp, tailOnTop)
    return styledBubbleCorners(style, isFromMe, isFirstInCluster, isLastInCluster, cornerRadiusDp).toShape()
}

/** The four corner sizes of a bubble, start/end following the layout direction. */
data class BubbleCorners(val topStart: Dp, val topEnd: Dp, val bottomEnd: Dp, val bottomStart: Dp) {
    fun toShape(): RoundedCornerShape =
        RoundedCornerShape(topStart = topStart, topEnd = topEnd, bottomEnd = bottomEnd, bottomStart = bottomStart)
}

/**
 * Corner sizes for the chosen [WuppBubbleStyle] (a tailed bubble counts as its plain rounded
 * body). [isFromMe] decides which side is the sender's; first/last tell where the bubble sits in a
 * run of messages from one person.
 */
fun styledBubbleCorners(
    style: com.wa.beastclient.ui.theme.WuppBubbleStyle,
    isFromMe: Boolean,
    isFirstInCluster: Boolean,
    isLastInCluster: Boolean,
    cornerRadiusDp: Int
): BubbleCorners {
    val r = cornerRadiusDp.coerceIn(4, 24).dp
    // Joined corners on the sender's side, so a run of messages reads as one block.
    fun joinedOnSenderSide(big: Dp, joined: Dp): BubbleCorners {
        val senderTop = if (isFirstInCluster) big else joined
        val senderBottom = if (isLastInCluster) big else joined
        return if (isFromMe) {
            BubbleCorners(topStart = big, topEnd = senderTop, bottomEnd = senderBottom, bottomStart = big)
        } else {
            BubbleCorners(topStart = senderTop, topEnd = big, bottomEnd = big, bottomStart = senderBottom)
        }
    }
    return when (style) {
        // Material 3 Expressive bubbles: 20dp corners and no tail. Fully round (28dp) ends made
        // one-line bubbles look like swollen pills.
        com.wa.beastclient.ui.theme.WuppBubbleStyle.EXPRESSIVE -> joinedOnSenderSide(WuppRadius.XLarge, WuppRadius.XSmall)
        com.wa.beastclient.ui.theme.WuppBubbleStyle.AUTO,
        com.wa.beastclient.ui.theme.WuppBubbleStyle.CLASSIC,
        com.wa.beastclient.ui.theme.WuppBubbleStyle.OUTLINE -> BubbleCorners(r, r, r, r)
        com.wa.beastclient.ui.theme.WuppBubbleStyle.ROUND -> maxOf(r, 20.dp).let { BubbleCorners(it, it, it, it) }
        com.wa.beastclient.ui.theme.WuppBubbleStyle.STACK -> joinedOnSenderSide(maxOf(r, 18.dp), 5.dp)
        com.wa.beastclient.ui.theme.WuppBubbleStyle.LEAF -> {
            val big = maxOf(r, 18.dp)
            val small = 4.dp
            if (isFromMe) BubbleCorners(big, small, big, small) else BubbleCorners(small, big, small, big)
        }
        com.wa.beastclient.ui.theme.WuppBubbleStyle.SQUARE -> BubbleCorners(3.dp, 3.dp, 3.dp, 3.dp)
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
