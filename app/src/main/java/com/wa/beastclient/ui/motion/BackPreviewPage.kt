package com.wa.beastclient.ui.motion

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.navigation3.ui.LocalNavAnimatedContentScope
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

/** How a page looks while the back gesture is held. */
enum class BackPreviewStyle {
    /** Whole-screen pages: shrink, round the corners and lean with the finger. */
    Shrink,

    /**
     * Pages that share a top bar with the screen under them (Settings, Archived): only the
     * content would shrink there, so they slide toward the side they leave by instead.
     */
    Slide
}

/**
 * The back-gesture preview look for a page. [progress] is the gesture's 0..1 progress,
 * [swipeEdge] the edge it started from.
 */
fun Modifier.backPreview(
    progress: () -> Float,
    swipeEdge: () -> Int,
    style: BackPreviewStyle,
    isRtl: Boolean
): Modifier = graphicsLayer {
    val f = WuppMotion.backPreviewFraction(progress())
    if (f <= 0f) return@graphicsLayer
    when (style) {
        BackPreviewStyle.Shrink -> {
            val scale = lerp(1f, WuppMotion.BACK_SCALE, f)
            scaleX = scale
            scaleY = scale
            translationX = size.width * WuppMotion.BACK_LEAN_FRACTION * WuppMotion.backLeanDirection(swipeEdge()) * f
            shape = RoundedCornerShape(WuppMotion.BACK_CORNER.toPx() * f)
            clip = true
        }
        BackPreviewStyle.Slide -> {
            translationX = WuppMotion.forwardOffset(size.width.toInt(), isRtl) * f
        }
    }
}

/**
 * A full page shown over the current screen (Settings, Archived, Message info). It opens and
 * closes with [WuppMotion.pageEnter] / [WuppMotion.pageExit], and the back gesture shows the
 * shrink-and-lean preview before [onBack] runs.
 *
 * [backEnabled] = false hands Back to someone else, for example to clear a selection first.
 */
@Composable
fun BackPreviewPage(
    visible: Boolean,
    onBack: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    style: BackPreviewStyle = BackPreviewStyle.Shrink,
    content: @Composable () -> Unit
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = WuppMotion.pageEnter(isRtl, reducedMotion),
        exit = WuppMotion.pageExit(isRtl, reducedMotion)
    ) {
        BackPreviewContent(isOpen = visible, onBack, reducedMotion, backEnabled, style, isRtl, content)
    }
}

/** As above, driven by a [MutableTransitionState] so a caller can wait for the close to finish. */
@Composable
fun BackPreviewPage(
    visibleState: MutableTransitionState<Boolean>,
    onBack: () -> Unit,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
    backEnabled: Boolean = true,
    style: BackPreviewStyle = BackPreviewStyle.Shrink,
    content: @Composable () -> Unit
) {
    val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    AnimatedVisibility(
        visibleState = visibleState,
        modifier = modifier,
        enter = WuppMotion.pageEnter(isRtl, reducedMotion),
        exit = WuppMotion.pageExit(isRtl, reducedMotion)
    ) {
        BackPreviewContent(isOpen = visibleState.targetState, onBack, reducedMotion, backEnabled, style, isRtl, content)
    }
}

@Composable
private fun BackPreviewContent(
    isOpen: Boolean,
    onBack: () -> Unit,
    reducedMotion: Boolean,
    backEnabled: Boolean,
    style: BackPreviewStyle,
    isRtl: Boolean,
    content: @Composable () -> Unit
) {
    // Fresh for every opening, so a page never comes back still shrunk from the last swipe.
    val gesture = remember { Animatable(0f) }
    var edge by remember { mutableIntStateOf(WuppMotion.EDGE_LEFT) }
    val scope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = backEnabled && isOpen) { events ->
        try {
            events.collect { event ->
                edge = event.swipeEdge
                if (!reducedMotion) gesture.snapTo(event.progress)
            }
            onBack()
        } catch (e: CancellationException) {
            // Swiped back to stay: settle into the full page again.
            scope.launch { gesture.animateTo(0f, tween(WuppMotion.FADE_MS * 2)) }
            throw e
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .backPreview(progress = { gesture.value }, swipeEdge = { edge }, style = style, isRtl = isRtl)
    ) {
        content()
    }
}

/**
 * Rounds a navigation screen's corners while the back gesture shrinks it, so the preview looks
 * the same as [BackPreviewPage]. [leaving] is true only for the screen Back would close, so a
 * screen sliding under a newly opened one keeps square corners.
 */
@Composable
fun NavPageCorners(leaving: Boolean, reducedMotion: Boolean, content: @Composable () -> Unit) {
    // Always the same layout tree: switching reduced motion must not rebuild the screen inside.
    val rounds = leaving && !reducedMotion
    val transition = LocalNavAnimatedContentScope.current.transition
    val corner: Dp by transition.animateDp(
        transitionSpec = { tween(WuppMotion.BACK_MS, easing = { f -> WuppMotion.backPreviewFraction(f) }) },
        label = "nav_page_corner"
    ) { state -> if (state == EnterExitState.PostExit && rounds) WuppMotion.BACK_CORNER else 0.dp }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer {
                val px = corner.toPx()
                if (px > 0f) {
                    shape = RoundedCornerShape(px)
                    clip = true
                }
            }
    ) {
        content()
    }
}
