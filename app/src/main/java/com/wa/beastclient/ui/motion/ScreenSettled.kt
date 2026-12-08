package com.wa.beastclient.ui.motion

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Answers "has this screen finished sliding in?". Work the user can't see yet
 * (decoding photos, reading ahead) waits for it, so the slide gets the phone's
 * full attention and doesn't stutter halfway.
 *
 * Screens shown without a slide (tests, previews, dialogs) are always settled.
 */
val LocalScreenSettled = compositionLocalOf<() -> Boolean> { { true } }

/** Max wait, so nothing stays blank if a slide is cut short or never reports done. */
const val SCREEN_SETTLE_TIMEOUT_MS = 1_000L

/**
 * The open move eases out over its last stretch by only a few pixels, so the screen counts as
 * in after this long instead of waiting for the very end. Matches the old full-slide length,
 * so photos start as early as before.
 */
const val SCREEN_SETTLED_AFTER_MS = 280

/**
 * "Has this screen finished coming in?" for a navigation screen with this [transition]:
 * on its way in and either fully there or past [SCREEN_SETTLED_AFTER_MS]. Never while leaving.
 */
@Composable
fun rememberScreenSettled(transition: Transition<EnterExitState>): () -> Boolean {
    val nearlyIn = transition.animateFloat(
        transitionSpec = { tween(SCREEN_SETTLED_AFTER_MS) },
        label = "screen_nearly_in"
    ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
    return remember(transition, nearlyIn) {
        {
            transition.targetState == EnterExitState.Visible &&
                (transition.currentState == EnterExitState.Visible || nearlyIn.value >= 1f)
        }
    }
}

/** Suspends until [settled] is true (or [SCREEN_SETTLE_TIMEOUT_MS] passes). Returns at once when already settled. */
suspend fun awaitScreenSettled(settled: () -> Boolean) {
    if (settled()) return
    withTimeoutOrNull(SCREEN_SETTLE_TIMEOUT_MS) {
        snapshotFlow { settled() }.first { it }
    }
}
