package com.wa.beastclient.ui.calling

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import com.wa.beastclient.ui.components.rememberExpressiveMorphShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.wa.beastclient.R
import com.wa.beastclient.core.calling.CallUiState
import com.wa.beastclient.ui.icons.Icon
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** How far the thumb must travel, as a share of its track, to answer or decline. */
internal const val CALL_SLIDE_TRIGGER = 0.6f

/** What a finished slide does. [offsetFraction] runs from -1 (decline) to 1 (answer), in reading direction. */
internal enum class CallSlideResult { ANSWER, DECLINE, NONE }

internal fun resolveCallSlide(offsetFraction: Float): CallSlideResult = when {
    offsetFraction >= CALL_SLIDE_TRIGGER -> CallSlideResult.ANSWER
    offsetFraction <= -CALL_SLIDE_TRIGGER -> CallSlideResult.DECLINE
    else -> CallSlideResult.NONE
}

private val AcceptGreen = CallAnswerGreen
private val DeclineRed = CallHangUpRed

/**
 * Incoming call while the phone is locked: caller name and number at the top, a large photo,
 * a Message button and one bar to slide right to answer or left to decline. Big targets you
 * can't hit by accident in a pocket, and nothing else to tap.
 *
 * Follows the app theme (Material You colours), with the same backdrop and photo shape as the
 * unlocked call screen.
 */
@Composable
internal fun LockScreenIncomingCall(
    state: CallUiState,
    onAnswer: (audioOnly: Boolean) -> Unit,
    onDecline: () -> Unit,
    onOpenOfficialWa: () -> Unit,
    onMessage: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = voiceCallPalette()
    CallSystemBarIcons(lightBackground = !palette.onDark)
    Box(modifier = modifier.fillMaxSize()) {
        CallBackdrop()
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(56.dp))
            Text(
                text = state.peerName.ifBlank { stringResource(R.string.call_incoming_call) },
                style = MaterialTheme.typography.displaySmall,
                color = palette.content,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (state.isVideo) Icons.Rounded.Videocam else Icons.Rounded.Call,
                    contentDescription = null,
                    tint = palette.contentVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                val subtitle = callerSubtitle(state) ?: state.statusText
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = palette.contentVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // The photo shrinks to fit landscape and short screens instead of overlapping.
                val avatarSize = (maxHeight / 1.7f).coerceIn(48.dp, 168.dp)
                CallAvatarStage(state = state, avatarSize = avatarSize, palette = palette)
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                modifier = Modifier.fillMaxWidth()
            ) {
                CallPillButton(
                    icon = Icons.AutoMirrored.Rounded.Chat,
                    label = stringResource(R.string.call_message),
                    onClick = onMessage
                )
                if (state.canAnswerInApp && state.isVideo) {
                    CallPillButton(
                        icon = Icons.Rounded.Call,
                        label = stringResource(R.string.ui_call_answer_audio_only),
                        onClick = { onAnswer(true) }
                    )
                }
            }
            Spacer(Modifier.height(28.dp))
            CallSlideBar(
                answerLabel = if (state.canAnswerInApp) {
                    stringResource(R.string.call_slide_to_accept)
                } else {
                    stringResource(R.string.ui_call_open_in_official_app)
                },
                declineLabel = stringResource(R.string.call_decline),
                answerIcon = if (state.isVideo && state.canAnswerInApp) Icons.Rounded.Videocam else Icons.Rounded.Call,
                onAnswer = { if (state.canAnswerInApp) onAnswer(false) else onOpenOfficialWa() },
                onDecline = onDecline
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun CallPillButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .widthIn(max = 220.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * One bar: decline at the start, "slide to accept" at the end, a round thumb in the middle.
 * Slide it most of the way to either side. A tap only nudges it, to show it moves.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CallSlideBar(
    answerLabel: String,
    declineLabel: String,
    answerIcon: ImageVector,
    onAnswer: () -> Unit,
    onDecline: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    var settled by remember { mutableStateOf(false) }
    val latestAnswer by rememberUpdatedState(onAnswer)
    val latestDecline by rememberUpdatedState(onDecline)
    val thumbSize = 76.dp
    val barHeight = 92.dp

    // A gentle side-to-side hint while nobody touches it.
    val hint = rememberInfiniteTransition(label = "slideHint")
    val hintShift by hint.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400), RepeatMode.Reverse),
        label = "slideHintShift"
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(barHeight)
            .clip(RoundedCornerShape(barHeight / 2))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .testTag("call_slide_bar"),
        contentAlignment = Alignment.Center
    ) {
        val density = LocalDensity.current
        val onBar = MaterialTheme.colorScheme.onSurface
        val travelPx = with(density) { ((maxWidth - thumbSize) / 2 - 8.dp).toPx() }.coerceAtLeast(1f)
        val fraction = offset.value / travelPx
        val dir = if (isRtl) -1f else 1f

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = declineLabel,
                color = onBar.copy(alpha = (1f + fraction.coerceAtMost(0f)).coerceIn(0.3f, 1f)),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Start,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(thumbSize + 16.dp))
            Text(
                text = answerLabel,
                color = onBar.copy(alpha = (1f - fraction.coerceAtLeast(0f)).coerceIn(0.3f, 1f)),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }

        val thumbColor = when {
            fraction >= CALL_SLIDE_TRIGGER -> AcceptGreen
            fraction <= -CALL_SLIDE_TRIGGER -> DeclineRed
            else -> MaterialTheme.colorScheme.primary
        }
        val iconTint = if (thumbColor == MaterialTheme.colorScheme.primary) MaterialTheme.colorScheme.onPrimary else Color.White
        val thumbShape = rememberExpressiveMorphShape(
            start = MaterialShapes.Circle,
            end = MaterialShapes.Cookie9Sided,
            progress = (abs(fraction) / CALL_SLIDE_TRIGGER).coerceIn(0f, 1f)
        )
        val restingNudge = if (offset.value == 0f && !settled) with(density) { (hintShift * 6.dp.toPx()) } else 0f
        Box(
            modifier = Modifier
                .offset { IntOffset(((offset.value + restingNudge) * dir).roundToInt(), 0) }
                .size(thumbSize)
                .clip(thumbShape)
                .background(thumbColor)
                .semantics {
                    contentDescription = answerLabel
                    customActions = listOf(
                        CustomAccessibilityAction(answerLabel) { latestAnswer(); true },
                        CustomAccessibilityAction(declineLabel) { latestDecline(); true }
                    )
                }
                .pointerInput(travelPx, isRtl) {
                    var crossed = false
                    detectHorizontalDragGestures(
                        onDragStart = { crossed = false },
                        onDragEnd = {
                            when (resolveCallSlide(offset.value / travelPx)) {
                                CallSlideResult.ANSWER -> {
                                    settled = true
                                    scope.launch { offset.animateTo(travelPx, spring(stiffness = Spring.StiffnessMediumLow)) }
                                    latestAnswer()
                                }
                                CallSlideResult.DECLINE -> {
                                    settled = true
                                    scope.launch { offset.animateTo(-travelPx, spring(stiffness = Spring.StiffnessMediumLow)) }
                                    latestDecline()
                                }
                                CallSlideResult.NONE -> scope.launch {
                                    offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy))
                                }
                            }
                        },
                        onDragCancel = {
                            scope.launch { offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy)) }
                        }
                    ) { change, dragAmount ->
                        if (settled) return@detectHorizontalDragGestures
                        change.consume()
                        val next = (offset.value + dragAmount * dir).coerceIn(-travelPx, travelPx)
                        scope.launch { offset.snapTo(next) }
                        val past = abs(next / travelPx) >= CALL_SLIDE_TRIGGER
                        if (past != crossed) {
                            crossed = past
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                    }
                }
                .clickable {
                    // A tap shows that it slides, instead of doing anything by accident.
                    if (settled) return@clickable
                    scope.launch {
                        offset.animateTo(travelPx * 0.25f, tween(160))
                        offset.animateTo(0f, spring(dampingRatio = Spring.DampingRatioNoBouncy))
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = answerIcon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}
