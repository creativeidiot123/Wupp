package com.wa.beastclient.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wa.beastclient.R
import com.wa.beastclient.core.i18n.appString
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.appearance.HomeAppearanceManager
import com.wa.beastclient.ui.icons.Icon
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.LocalWuppBubbleRadiusDp
import com.wa.beastclient.ui.theme.LocalWuppBubbleStyle
import com.wa.beastclient.ui.theme.WuppTextSize

/** What the other person is doing right now, from the chat's stored typing state. */
enum class TypingKind { NONE, TYPING, RECORDING }

fun typingKindOf(presence: String?): TypingKind = when {
    presence.isNullOrBlank() -> TypingKind.NONE
    presence.equals(WaRealtimeService.TYPING_STATE_RECORDING, ignoreCase = true) ||
        presence.equals("recording", ignoreCase = true) -> TypingKind.RECORDING
    else -> TypingKind.TYPING
}

/**
 * "typing…" / "recording audio…" in the app's language, or "Ali is typing…" when a group
 * member's name is known. Empty when nobody is typing.
 */
fun typingStatusLabel(presence: String?, senderName: String = ""): String {
    val name = senderName.trim()
    return when (typingKindOf(presence)) {
        TypingKind.NONE -> ""
        TypingKind.TYPING ->
            if (name.isNotEmpty()) appString(R.string.chat_status_member_typing, name)
            else appString(R.string.chat_status_typing)
        TypingKind.RECORDING ->
            if (name.isNotEmpty()) appString(R.string.chat_status_member_recording, name)
            else appString(R.string.chat_status_recording)
    }
}

/**
 * The bubble with three bouncing dots shown under the newest message while the other
 * person types, like the official app. It stays until they stop, their message arrives,
 * or the safety timeout passes. In groups it shows who is typing.
 *
 * Springs in (Material 3 Expressive motion): the row opens with a spatial spring while the
 * bubble pops up from its bottom corner with a little bounce, and the color fades in without
 * overshooting. When their message lands, the bubble shrinks back and the message takes its place.
 */
@Composable
fun TypingBubble(
    kind: TypingKind,
    senderName: String,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val context = LocalContext.current
    val appearance by HomeAppearanceManager.config.collectAsStateWithLifecycle()
    val reducedMotion = remember(appearance.reducedMotion, context) {
        HomeAppearanceManager.isReducedMotionEffective(context, appearance)
    }
    val visible = kind != TypingKind.NONE
    // Keep showing the last kind while the bubble animates away.
    val shownKind = remember { mutableKindHolder() }
    if (visible) shownKind.value = kind
    val label = typingStatusLabel(
        if (shownKind.value == TypingKind.RECORDING) WaRealtimeService.TYPING_STATE_RECORDING
        else WaRealtimeService.TYPING_STATE_TYPING,
        senderName
    )
    val shape = styledBubbleShape(
        style = LocalWuppBubbleStyle.current,
        isFromMe = false,
        showTail = false,
        isFirstInCluster = true,
        isLastInCluster = true,
        cornerRadiusDp = LocalWuppBubbleRadiusDp.current
    )

    val motion = MaterialTheme.motionScheme
    // Grow from the bubble's bottom start corner, the side incoming messages sit on.
    val origin = if (LocalLayoutDirection.current == LayoutDirection.Rtl) {
        TransformOrigin(1f, 1f)
    } else {
        TransformOrigin(0f, 1f)
    }

    AnimatedVisibility(
        visible = visible,
        modifier = modifier.fillMaxWidth(),
        enter = if (reducedMotion) EnterTransition.None else {
            // Spatial springs move and resize (they may bounce); the fade uses an effects spring.
            expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) +
                scaleIn(motion.defaultSpatialSpec(), initialScale = 0.6f, transformOrigin = origin) +
                fadeIn(motion.fastEffectsSpec())
        },
        exit = if (reducedMotion) ExitTransition.None else {
            // Leaving is quicker and doesn't bounce, so the arriving message isn't pushed around.
            shrinkVertically(motion.fastEffectsSpec(), shrinkTowards = Alignment.Top) +
                scaleOut(motion.fastEffectsSpec(), targetScale = 0.8f, transformOrigin = origin) +
                fadeOut(motion.fastEffectsSpec())
        },
        label = "typing_bubble"
    ) {
        Row(modifier = Modifier.padding(start = 4.dp, end = 64.dp, top = 4.dp, bottom = 2.dp)) {
            Column(
                modifier = Modifier
                    .widthIn(min = 64.dp)
                    .background(colors.incomingBubble, shape)
                    .semantics { contentDescription = label }
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                if (senderName.isNotBlank()) {
                    Text(
                        text = senderName,
                        color = colors.brightGreen,
                        fontSize = WuppTextSize.BodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (shownKind.value == TypingKind.RECORDING) {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            tint = colors.brightGreen,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    TypingDots(
                        color = colors.textSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/** Plain holder (no recomposition on write): the kind to keep drawing while the bubble leaves. */
private class KindHolder(var value: TypingKind)

private fun mutableKindHolder() = KindHolder(TypingKind.TYPING)
