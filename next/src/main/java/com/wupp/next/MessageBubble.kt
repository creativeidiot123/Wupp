package com.wupp.next

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import kotlin.math.ceil
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun Bubble(
    message: Message, group: Boolean, first: Boolean, last: Boolean,
    onRetry: () -> Unit, onReply: (() -> Unit)?, onQuote: (String) -> Unit
) {
    val theme = LocalWaColors.current
    val scheme = MaterialTheme.colorScheme
    val sender = group && !message.mine
    val tint = remember(group, message.author, message.mine, scheme) {
        when {
            sender -> groupSenderBubbleTint(message.author, scheme.primary, theme.isDark)
            group -> scheme.groupBubbleTint()
            else -> null
        }
    }
    val colors = remember(tint, theme) { tint?.let { theme.insideVividBubble(it) } ?: theme }
    val fill = if (message.mine) colors.outgoingBubble else colors.incomingBubble
    var actions by remember { mutableStateOf(false) }
    val outline by androidx.compose.animation.core.animateFloatAsState(
        if (actions) 1f else 0f, MaterialTheme.motionScheme.fastEffectsSpec(), label = "bubble_selection")
    val clipboard = androidx.compose.ui.platform.LocalContext.current
        .getSystemService(android.content.ClipboardManager::class.java)
    // A deleted message has nothing left to quote or copy.
    SwipeToReplyBox(if (message.revoked) null else onReply) {
        Row(Modifier.fillMaxWidth().padding(
            top = if (first) 10.dp else 2.dp, start = if (message.mine) 44.dp else 0.dp,
            end = when { message.mine -> 0.dp; sender -> 28.dp; else -> 40.dp }
        ), horizontalArrangement = if (message.mine) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Bottom) {
            if (sender) {
                if (last) SenderAvatar(message.author, tint!!.scheme) else Spacer(Modifier.width(28.dp))
                Spacer(Modifier.width(6.dp))
            }
            Column(Modifier.widthIn(max = 340.dp)) {
                if (sender && first) Text(message.author, Modifier.padding(start = 8.dp, bottom = 3.dp),
                    color = tint!!.label, fontWeight = FontWeight.SemiBold, fontSize = WuppTextSize.BodySmall)
                val shape = expressiveBubbleCorners(message.mine, first, last).toShape()
                val border = if (outline > 0f) Modifier.border(2.dp,
                    (tint?.accent ?: scheme.primary).copy(alpha = outline), shape) else Modifier
                Column(Modifier.clip(shape).background(fill).then(border)
                    .combinedClickable(enabled = !message.revoked, onClick = {}, onLongClick = { actions = true })
                    .padding(horizontal = 12.dp, vertical = 6.dp)) {
                    message.quote?.let {
                        val id = message.quoteId
                        Box(if (id == null) Modifier else Modifier.clickable { onQuote(id) }) {
                            Quote(it.substringBefore(" · "), it.substringAfter(" · "), colors)
                        }
                        Spacer(Modifier.height(5.dp))
                    }
                    MessageText(message, colors)
                    if (message.delivery == Delivery.Failed) {
                        TextButton(onClick = onRetry) { Text(stringResource(R.string.link_retry), color = colors.textPrimary) }
                    } else if (message.delivery == Delivery.Unconfirmed) {
                        Text(stringResource(R.string.link_uncertain), style = MaterialTheme.typography.labelSmall,
                            color = colors.textPrimary)
                    }
                }
                DropdownMenu(actions, { actions = false }) {
                    if (onReply != null) DropdownMenuItem({ Text(stringResource(R.string.ui_full_screen_media_viewer_reply)) }, { actions = false; onReply() })
                    DropdownMenuItem({ Text(stringResource(R.string.ui_git_hub_copy)) }, {
                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Message", message.text))
                        actions = false
                    })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun SenderAvatar(name: String, scheme: ColorScheme) {
    val shape = remember(name) {
        when (Math.floorMod(name.hashCode(), 4)) {
            0 -> MaterialShapes.Cookie9Sided
            1 -> MaterialShapes.Sunny
            2 -> MaterialShapes.Clover4Leaf
            else -> MaterialShapes.SoftBurst
        }
    }.toShape()
    GeneratedAvatarPlaceholder(name, AvatarPlaceholderGlyph.PERSON, 28.dp, Modifier.clip(shape), scheme)
}

@Composable
internal fun Quote(author: String, body: String, colors: WaColors, composer: Boolean = false) {
    Row((if (composer) Modifier.fillMaxWidth() else Modifier.widthIn(min = 148.dp)).height(IntrinsicSize.Min).clip(RoundedCornerShape(WuppRadius.Medium)).background(colors.quotedBg)) {
        Spacer(Modifier.width(if (composer) 3.5.dp else 3.dp).fillMaxHeight().background(colors.brightGreen))
        Column(Modifier.padding(start = 9.dp, end = if (composer) 28.dp else 9.dp, top = 6.dp, bottom = 6.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(author, color = colors.brightGreen, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(body, color = colors.textSecondary, style = MaterialTheme.typography.bodySmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

// Same text width, last-line gap and timestamp baseline as Wupp's InlineTimestampMessage.
@Composable
private fun MessageText(message: Message, colors: WaColors) {
    val style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.5.sp, lineHeight = 20.5.sp)
    val probe = rememberTextMeasurer()
    val secondary = if (message.mine && colors.isDark) Color.White.copy(alpha = .66f) else colors.textSecondary
    val body = if (message.revoked) stringResource(R.string.message_deleted) else message.text
    val shown = if (message.revoked) style.copy(fontStyle = FontStyle.Italic) else style
    Layout(content = {
        Text(body, color = if (message.revoked) secondary else colors.textPrimary, style = shown)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(clock(message.time), color = secondary, fontSize = WuppTextSize.Caption, lineHeight = 13.sp)
            if (message.mine && message.delivery != Delivery.Failed) {
                ReceiptGlyph(receiptLevelOf(message.delivery.name), colors.textPrimary, message.delivery.name)
            }
        }
    }) { parts, bounds ->
        val max = bounds.maxWidth
        val layout = probe.measure(body, shown, constraints = Constraints(maxWidth = max))
        val longest = (0 until layout.lineCount).maxOfOrNull { layout.getLineRight(it) - layout.getLineLeft(it) } ?: 0f
        val width = if (layout.lineCount > 1) (ceil(longest).toInt() + 1).coerceIn(0, max) else max
        val text = parts[0].measure(Constraints(maxWidth = width))
        val meta = parts[1].measure(Constraints(maxWidth = max))
        val lastRight = if (layout.lineCount > 0) layout.getLineRight(layout.lineCount - 1).roundToInt() else text.width
        val combined = lastRight + 8.dp.roundToPx() + meta.width
        val fits = combined <= max
        val total = maxOf(text.width, if (fits) combined else meta.width).coerceIn(bounds.minWidth, max)
        val top = 1.dp.roundToPx()
        val y = if (fits) (top + text.height - meta.height + 1.5.dp.roundToPx()).coerceAtLeast(0)
            else top + text.height + 2.dp.roundToPx()
        layout(total, maxOf(top + text.height, y + meta.height)) {
            text.placeRelative(0, top)
            meta.placeRelative(total - meta.width, y)
        }
    }
}
