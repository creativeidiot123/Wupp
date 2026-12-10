package com.wa.beastclient.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.data.db.WaDao
import com.wa.beastclient.ui.haptics.FilledTonalButton
import com.wa.beastclient.ui.haptics.IconButton
import com.wa.beastclient.ui.haptics.RadioButton
import com.wa.beastclient.ui.haptics.Surface
import com.wa.beastclient.ui.haptics.TextButton
import com.wa.beastclient.ui.haptics.ripple
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppUse24Hour
import com.wa.beastclient.ui.theme.WaColors
import com.wa.beastclient.ui.theme.WuppRadius
import com.wa.beastclient.ui.theme.WuppTextSize

internal const val PINNED_INDICATOR_MAX_SEGMENTS = 5

internal data class PinnedIndicatorWindow(
    val segmentCount: Int,
    val activeSlot: Int
)

/**
 * Maps any pinned message count and active index into a bounded vertical indicator window
 * (at most [maxSegments] pills) so the left rail stays balanced inside the 56 dp floating pill.
 */
internal fun resolvePinnedIndicatorWindow(
    activeIndex: Int,
    totalCount: Int,
    maxSegments: Int = PINNED_INDICATOR_MAX_SEGMENTS
): PinnedIndicatorWindow {
    if (totalCount <= 0 || maxSegments <= 0) return PinnedIndicatorWindow(0, 0)
    val safeIndex = activeIndex.coerceIn(0, totalCount - 1)
    if (totalCount <= maxSegments) {
        return PinnedIndicatorWindow(segmentCount = totalCount, activeSlot = safeIndex)
    }
    val half = maxSegments / 2
    val windowStart = (safeIndex - half).coerceIn(0, totalCount - maxSegments)
    return PinnedIndicatorWindow(segmentCount = maxSegments, activeSlot = safeIndex - windowStart)
}

internal fun nextPinnedIndex(currentIndex: Int, totalCount: Int): Int {
    if (totalCount <= 1) return 0
    val safe = currentIndex.coerceIn(0, totalCount - 1)
    return (safe + 1) % totalCount
}

internal fun pinnedSheetCardShape(index: Int, totalCount: Int): RoundedCornerShape {
    val outer = WuppRadius.XLarge
    val inner = WuppRadius.XSmall
    return when {
        totalCount <= 1 -> RoundedCornerShape(outer)
        index == 0 -> RoundedCornerShape(
            topStart = outer,
            topEnd = outer,
            bottomStart = inner,
            bottomEnd = inner
        )
        index == totalCount - 1 -> RoundedCornerShape(
            topStart = inner,
            topEnd = inner,
            bottomStart = outer,
            bottomEnd = outer
        )
        else -> RoundedCornerShape(inner)
    }
}

internal fun defaultPinnedSenderLabel(message: MessageEntity): String = when {
    message.isFromMe -> appString(R.string.ui_call_you)
    message.senderName.isNotBlank() -> message.senderName
    else -> ""
}

internal fun formatPinnedPreviewBody(message: MessageEntity): String =
    WaDao.previewTextFor(message)
        .ifBlank { message.body }
        .replace(Regex("\\s+"), " ")
        .trim()

/**
 * Material 3 Expressive floating pinned message pill nested at the top of the chat sheet.
 *
 * Uses a full pill container (`CircleShape`, `surfaceContainerHigh`), a vertical segmented
 * indicator rail on the leading edge, emphasized tabular counter typography, sender-weighted
 * single-line preview with animated vertical transitions, a dismiss action, and a concentric
 * circular primary button to open all pinned messages.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PinnedMessageBanner(
    pinnedMessages: List<MessageEntity>,
    activeIndex: Int,
    onActiveIndexChange: (Int) -> Unit,
    onMessageClick: (MessageEntity) -> Unit,
    onDismissClick: () -> Unit,
    onShowAllClick: () -> Unit,
    modifier: Modifier = Modifier,
    resolveSenderLabel: (MessageEntity) -> String = ::defaultPinnedSenderLabel
) {
    if (pinnedMessages.isEmpty()) return

    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme
    val isDark = scheme.surface.luminance() < 0.5f

    val safeIndex = activeIndex.coerceIn(0, pinnedMessages.lastIndex)
    val current = pinnedMessages[safeIndex]

    val contentInteraction = remember { MutableInteractionSource() }
    val dismissInteraction = remember { MutableInteractionSource() }
    val listInteraction = remember { MutableInteractionSource() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .expressivePressScale(contentInteraction, pressedScale = 0.985f),
        shape = CircleShape,
        color = scheme.surfaceContainerHigh,
        shadowElevation = if (isDark) 2.dp else 3.dp,
        border = BorderStroke(
            width = 1.dp,
            color = scheme.outlineVariant.copy(alpha = if (isDark) 0.42f else 0.24f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 56.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = contentInteraction,
                        indication = ripple(),
                        role = Role.Button,
                        onClick = {
                            onMessageClick(current)
                            if (pinnedMessages.size > 1) {
                                onActiveIndexChange(nextPinnedIndex(safeIndex, pinnedMessages.size))
                            }
                        }
                    )
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PinnedVerticalIndicator(
                    activeIndex = safeIndex,
                    totalCount = pinnedMessages.size
                )

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    val headerText = if (pinnedMessages.size > 1) {
                        stringResource(
                            R.string.pinned_message_counter_header,
                            safeIndex + 1,
                            pinnedMessages.size
                        )
                    } else {
                        stringResource(R.string.message_info_pinned)
                    }
                    Text(
                        text = headerText,
                        style = MaterialTheme.typography.labelMediumEmphasized.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = scheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(1.dp))

                    AnimatedContent(
                        targetState = safeIndex to current,
                        transitionSpec = {
                            (slideInVertically(motion.fastSpatialSpec()) { it / 2 } +
                                fadeIn(motion.fastEffectsSpec())) togetherWith
                                (slideOutVertically(motion.fastSpatialSpec()) { -it / 2 } +
                                    fadeOut(motion.fastEffectsSpec()))
                        },
                        contentKey = { (idx, msg) -> "$idx:${msg.id}:${msg.body}" },
                        label = "pinned_preview_anim"
                    ) { (_, targetMsg) ->
                        val senderLabel = resolveSenderLabel(targetMsg).trim()
                        val previewBody = formatPinnedPreviewBody(targetMsg)
                        val previewText = remember(senderLabel, previewBody, scheme) {
                            buildAnnotatedString {
                                if (senderLabel.isNotEmpty()) {
                                    withStyle(
                                        SpanStyle(
                                            color = scheme.onSurface,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ) {
                                        append(senderLabel)
                                        append(": ")
                                    }
                                    withStyle(
                                        SpanStyle(
                                            color = scheme.onSurfaceVariant,
                                            fontWeight = FontWeight.Normal
                                        )
                                    ) {
                                        append(previewBody)
                                    }
                                } else {
                                    withStyle(
                                        SpanStyle(
                                            color = scheme.onSurface,
                                            fontWeight = FontWeight.Normal
                                        )
                                    ) {
                                        append(previewBody)
                                    }
                                }
                            }
                        }
                        Text(
                            text = previewText,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            IconButton(
                onClick = onDismissClick,
                interactionSource = dismissInteraction,
                modifier = Modifier
                    .size(36.dp)
                    .expressivePressScale(dismissInteraction, pressedScale = 0.88f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = stringResource(R.string.pinned_message_dismiss),
                    tint = scheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(4.dp))

            // 40 dp circular primary button inset 8 dp inside a 56 dp pill (outer 28 - 8 = inner 20).
            Surface(
                onClick = onShowAllClick,
                shape = CircleShape,
                color = scheme.primary,
                contentColor = scheme.onPrimary,
                interactionSource = listInteraction,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(40.dp)
                    .expressivePressScale(listInteraction, pressedScale = 0.88f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.FormatListBulleted,
                        contentDescription = stringResource(R.string.pinned_messages_show_all),
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PinnedVerticalIndicator(
    activeIndex: Int,
    totalCount: Int,
    modifier: Modifier = Modifier
) {
    val window = resolvePinnedIndicatorWindow(activeIndex, totalCount)
    if (window.segmentCount <= 0) return

    val scheme = MaterialTheme.colorScheme
    val motion = MaterialTheme.motionScheme

    val (activeHeight: Dp, inactiveHeight: Dp, spacing: Dp) = when (window.segmentCount) {
        1 -> Triple(24.dp, 24.dp, 0.dp)
        2 -> Triple(14.dp, 8.dp, 3.dp)
        3 -> Triple(12.dp, 6.dp, 3.dp)
        4 -> Triple(10.dp, 5.dp, 2.5.dp)
        else -> Triple(9.dp, 4.dp, 2.dp)
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterVertically)
    ) {
        for (slot in 0 until window.segmentCount) {
            val isActive = slot == window.activeSlot
            val segmentHeight by animateDpAsState(
                targetValue = if (isActive) activeHeight else inactiveHeight,
                animationSpec = motion.fastSpatialSpec(),
                label = "pinned_indicator_height_$slot"
            )
            val segmentColor by animateColorAsState(
                targetValue = if (isActive) {
                    scheme.primary
                } else {
                    scheme.onSurfaceVariant.copy(alpha = 0.30f)
                },
                animationSpec = motion.fastEffectsSpec(),
                label = "pinned_indicator_color_$slot"
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(segmentHeight)
                    .clip(CircleShape)
                    .background(segmentColor)
            )
        }
    }
}

/**
 * Material 3 Expressive modal sheet showing every pinned message in the chat.
 * Tapping a card jumps directly to that message and syncs the floating pill's active slot;
 * each item also exposes an explicit Unpin action.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PinnedMessagesSheet(
    pinnedMessages: List<MessageEntity>,
    activeIndex: Int,
    isBannerDismissed: Boolean,
    onDismiss: () -> Unit,
    onShowBanner: () -> Unit,
    onSelectMessage: (index: Int, message: MessageEntity) -> Unit,
    onUnpinMessage: (MessageEntity) -> Unit,
    resolveSenderLabel: (MessageEntity) -> String = ::defaultPinnedSenderLabel
) {
    if (pinnedMessages.isEmpty()) {
        LaunchedEffect(Unit) { onDismiss() }
        return
    }

    val scheme = MaterialTheme.colorScheme
    val use24Hour = LocalWuppUse24Hour.current
    val safeActiveIndex = activeIndex.coerceIn(0, pinnedMessages.lastIndex)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = RoundedCornerShape(topStart = WuppRadius.Sheet, topEnd = WuppRadius.Sheet),
        containerColor = scheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PushPin,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }

                Text(
                    text = stringResource(R.string.pinned_messages_sheet_title),
                    style = MaterialTheme.typography.titleLargeEmphasized,
                    color = scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )

                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(scheme.secondaryContainer)
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = pinnedMessages.size.toString(),
                        style = MaterialTheme.typography.labelMediumEmphasized.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        color = scheme.onSecondaryContainer
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                if (isBannerDismissed) {
                    FilledTonalButton(
                        onClick = onShowBanner,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.pinned_messages_show_banner),
                            style = MaterialTheme.typography.labelLargeEmphasized
                        )
                    }
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(
                    items = pinnedMessages,
                    key = { _, msg -> msg.id }
                ) { index, msg ->
                    val isSelected = index == safeActiveIndex
                    val senderLabel = resolveSenderLabel(msg).ifBlank {
                        stringResource(R.string.pinned_message_banner_label)
                    }
                    val previewBody = formatPinnedPreviewBody(msg)
                    val timeText = formatMessageClock(
                        epochMs = msg.timestamp,
                        includeSeconds = false,
                        use24Hour = use24Hour
                    )
                    val rowInteraction = remember { MutableInteractionSource() }
                    val unpinInteraction = remember { MutableInteractionSource() }

                    Surface(
                        onClick = { onSelectMessage(index, msg) },
                        shape = pinnedSheetCardShape(index, pinnedMessages.size),
                        color = if (isSelected) {
                            scheme.secondaryContainer.copy(alpha = 0.72f)
                        } else {
                            scheme.surfaceContainerHigh
                        },
                        interactionSource = rowInteraction,
                        modifier = Modifier
                            .fillMaxWidth()
                            .expressivePressScale(rowInteraction, pressedScale = 0.99f)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) scheme.primary
                                        else scheme.surfaceContainerHighest
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = (index + 1).toString(),
                                    style = MaterialTheme.typography.labelMediumEmphasized.copy(
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = if (isSelected) scheme.onPrimary else scheme.onSurfaceVariant
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = senderLabel,
                                        style = MaterialTheme.typography.labelLargeEmphasized,
                                        color = scheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (timeText.isNotEmpty()) {
                                        Text(
                                            text = timeText,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    text = previewBody,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            Surface(
                                onClick = { onUnpinMessage(msg) },
                                shape = CircleShape,
                                color = scheme.surfaceContainerHighest,
                                contentColor = scheme.onSurfaceVariant,
                                interactionSource = unpinInteraction,
                                modifier = Modifier
                                    .expressivePressScale(unpinInteraction, pressedScale = 0.92f)
                            ) {
                                Text(
                                    text = stringResource(R.string.unpin_message),
                                    style = MaterialTheme.typography.labelMediumEmphasized,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Native WhatsApp duration selection dialog for pinning a message.
 * Options: 24 hours, 7 days (default), 30 days.
 */
@Composable
fun PinDurationDialog(
    onDismiss: () -> Unit,
    onConfirm: (durationSec: Long) -> Unit,
    colors: WaColors = LocalWaColors.current
) {
    val options = listOf(
        Pair(stringResource(R.string.pin_duration_24h), 86400L),
        Pair(stringResource(R.string.pin_duration_7d), 604800L),
        Pair(stringResource(R.string.pin_duration_30d), 2592000L)
    )
    var selectedDuration by remember { mutableLongStateOf(604800L) } // 7 days is WhatsApp default

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.elevatedBar,
        titleContentColor = colors.textPrimary,
        textContentColor = colors.textSecondary,
        title = {
            Text(
                text = stringResource(R.string.pin_message_title),
                fontWeight = FontWeight.SemiBold,
                fontSize = WuppTextSize.TitleLarge
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.pin_message_subtitle),
                    fontSize = WuppTextSize.Body,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                options.forEach { (label, durationSec) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectedDuration = durationSec }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedDuration == durationSec,
                            onClick = { selectedDuration = durationSec },
                            colors = RadioButtonDefaults.colors(
                                selectedColor = colors.accentGreen,
                                unselectedColor = colors.textSecondary
                            )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = label,
                            fontSize = WuppTextSize.BodyLarge,
                            color = colors.textPrimary
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedDuration) }) {
                Text(
                    text = stringResource(R.string.pin_message),
                    color = colors.accentGreen,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    color = colors.textSecondary
                )
            }
        }
    )
}
