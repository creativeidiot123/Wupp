package com.wa.beastclient.ui.haptics

import android.os.SystemClock
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch

/**
 * Tap haptics: a light tick on buttons, rows, switches and menu items.
 *
 * Plain tappable things get it from [HapticIndication], set as the app's default tap effect in
 * WuppTheme. Material buttons, switches and menu items draw their own ripple, so Wupp uses the
 * same-named versions in this package (see HapticMaterial.kt), which tick before calling back.
 * Everything follows the phone's "Touch feedback" setting and Wupp's own Haptic feedback switch.
 */
val LocalWuppTapHaptics = staticCompositionLocalOf { true }

object TapHaptics {
    /** Ticks closer together than this are one tap (a button inside a tappable row, for example). */
    private const val SAME_TAP_MS = 80L
    private var lastTickAt = 0L
    private var lastLongPressAt = 0L

    /** One tick. Call on the main thread. */
    fun perform(haptics: HapticFeedback, type: HapticFeedbackType = HapticFeedbackType.ContextClick) {
        val now = SystemClock.uptimeMillis()
        if (now - lastTickAt < SAME_TAP_MS) return
        lastTickAt = now
        haptics.performHapticFeedback(type)
    }

    /** True when a long-press buzz played since [since] (so letting go shouldn't tick too). */
    internal fun longPressedSince(since: Long): Boolean = lastLongPressAt >= since

    /**
     * The phone's haptics, noting each long-press buzz. Compose's long-press handling and Wupp's
     * own long-press code both buzz through this, so [HapticIndication] can tell a let-go long
     * press from a tap.
     */
    fun notingLongPresses(platform: HapticFeedback): HapticFeedback = object : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            if (hapticFeedbackType == HapticFeedbackType.LongPress) lastLongPressAt = SystemClock.uptimeMillis()
            platform.performHapticFeedback(hapticFeedbackType)
        }
    }
}

/** A tick for a tap Wupp handles itself (a custom button, a keypad key). */
@Composable
fun rememberTapHaptic(type: HapticFeedbackType = HapticFeedbackType.ContextClick): () -> Unit {
    val haptics = LocalHapticFeedback.current
    val enabled = LocalWuppTapHaptics.current
    return remember(haptics, enabled, type) { { if (enabled) TapHaptics.perform(haptics, type) } }
}

/** An on or off tick for a switch-like control, given the new state. */
@Composable
fun rememberToggleHaptic(): (Boolean) -> Unit {
    val on = rememberTapHaptic(HapticFeedbackType.ToggleOn)
    val off = rememberTapHaptic(HapticFeedbackType.ToggleOff)
    return remember(on, off) { { checked -> if (checked) on() else off() } }
}

/** [onClick] with a tick first; the same lambda across recompositions. */
@Composable
fun tickThen(onClick: () -> Unit): () -> Unit {
    val tick = rememberTapHaptic()
    val latest = rememberUpdatedState(onClick)
    return remember(tick) { { tick(); latest.value() } }
}

/** [onCheckedChange] with an on or off tick first; null stays null (a read-only control). */
@Composable
internal fun toggleTickThen(onCheckedChange: ((Boolean) -> Unit)?): ((Boolean) -> Unit)? {
    val tick = rememberToggleHaptic()
    val latest = rememberUpdatedState(onCheckedChange)
    val wrapped: (Boolean) -> Unit = remember(tick) { { checked -> tick(checked); latest.value?.invoke(checked) } }
    return if (onCheckedChange == null) null else wrapped
}

/** Material's ripple plus a tap tick, for `indication = ripple()` in Wupp code. */
@Stable
fun ripple(
    bounded: Boolean = true,
    radius: Dp = Dp.Unspecified,
    color: Color = Color.Unspecified
): IndicationNodeFactory = HapticIndication(androidx.compose.material3.ripple(bounded, radius, color))

/**
 * Draws [visual] (normally the ripple) and ticks when a tap is let go. Letting go of a long press
 * doesn't tick, since the long press already buzzed; a press that turns into a scroll is
 * cancelled, not let go, so scrolling never ticks.
 */
class HapticIndication(private val visual: IndicationNodeFactory) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        TapHapticNode(interactionSource, visual.create(interactionSource))

    override fun equals(other: Any?): Boolean = other is HapticIndication && other.visual == visual
    override fun hashCode(): Int = visual.hashCode()
}

private class TapHapticNode(
    private val interactionSource: InteractionSource,
    visual: DelegatableNode
) : DelegatingNode(), CompositionLocalConsumerModifierNode {
    init {
        delegate(visual)
    }

    override fun onAttach() {
        coroutineScope.launch {
            var pressedAt = 0L
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> pressedAt = SystemClock.uptimeMillis()
                    is PressInteraction.Release -> {
                        // Dialogs and sheets get fresh phone haptics, so the long-press note may
                        // not reach them; a hold past the long-press time counts too.
                        val held = SystemClock.uptimeMillis() - pressedAt
                        val afterLongPress = pressedAt != 0L && (
                            TapHaptics.longPressedSince(pressedAt) ||
                                held >= currentValueOf(LocalViewConfiguration).longPressTimeoutMillis
                            )
                        if (!afterLongPress && currentValueOf(LocalWuppTapHaptics)) {
                            TapHaptics.perform(currentValueOf(LocalHapticFeedback))
                        }
                    }
                }
            }
        }
    }
}
