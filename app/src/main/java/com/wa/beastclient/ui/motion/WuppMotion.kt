package com.wa.beastclient.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.PathEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * How every full page in Wupp comes and goes: chats, contact info, Settings, Archived and
 * Message info all use these, so the whole app moves the same way.
 *
 * Opening a page is Android's own "forward and back" move, which Material 3 asks apps to use:
 * the new page slides in a short way (a tenth of the screen) and fades in during the first few
 * frames, while the page under it eases back a tenth. Going back is the mirror image. Nothing
 * travels the full width and nothing bounces.
 *
 * The fade is kept very short on purpose. Fading a page that has live glass blur makes the phone
 * draw it twice per frame, so it only happens for about 5 frames at the start, where the page
 * is moving fastest and the eye can't tell.
 *
 * The back gesture shows a preview: the page shrinks a little, rounds its corners and leans
 * with the finger, with the page it goes back to peeking out behind it. Let go to finish,
 * swipe back to stay.
 *
 * With reduced motion on, pages only fade (no sliding, shrinking or leaning).
 */
object WuppMotion {

    // ---- Opening and closing a page ------------------------------------------------------

    /** Material's "long 1" duration, for moves that cover the whole screen. */
    const val SCREEN_MS = 450

    /** How far pages move, as a share of the screen width. */
    const val SHIFT_FRACTION = 0.1f

    /** The short fade on the page that appears or leaves. */
    const val FADE_MS = 90
    const val ENTER_FADE_DELAY_MS = 50
    const val EXIT_FADE_DELAY_MS = 35

    /** Reduced motion: the old page fades out, then the new one fades in (Material short 2 / short 3). */
    const val REDUCED_FADE_OUT_MS = 100
    const val REDUCED_FADE_IN_MS = 150

    /**
     * Material's emphasized easing (quick start, very soft landing), the exact curve Android
     * uses. Built lazily because it needs the graphics library, which plain unit tests lack.
     */
    val Emphasized: Easing by lazy {
        PathEasing(
            Path().apply {
                moveTo(0f, 0f)
                cubicTo(0.05f, 0f, 0.133333f, 0.06f, 0.166666f, 0.4f)
                cubicTo(0.208333f, 0.82f, 0.25f, 1f, 1f, 1f)
            }
        )
    }

    /** A simpler emphasized curve for small moves inside a page (typing bubble, photo zoom). */
    val ScreenEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Where a page sits when it is the one opening (off toward the trailing edge). */
    fun forwardOffset(fullWidth: Int, isRtl: Boolean): Int =
        ((if (isRtl) -fullWidth else fullWidth) * SHIFT_FRACTION).roundToInt()

    /** Where a page sits when another page has opened over it. */
    fun backwardOffset(fullWidth: Int, isRtl: Boolean): Int = -forwardOffset(fullWidth, isRtl)

    private fun <T> move() = tween<T>(SCREEN_MS, easing = Emphasized)

    /** A page appearing on top (chat, contact info, Settings…). */
    fun pageEnter(isRtl: Boolean, reducedMotion: Boolean): EnterTransition =
        if (reducedMotion) {
            fadeIn(tween(REDUCED_FADE_IN_MS, delayMillis = REDUCED_FADE_OUT_MS))
        } else {
            slideInHorizontally(move()) { w -> forwardOffset(w, isRtl) } +
                fadeIn(tween(FADE_MS, delayMillis = ENTER_FADE_DELAY_MS, easing = LinearEasing))
        }

    /** A page on top going away again (the back arrow, or a back press without a swipe). */
    fun pageExit(isRtl: Boolean, reducedMotion: Boolean): ExitTransition =
        if (reducedMotion) {
            fadeOut(tween(REDUCED_FADE_OUT_MS))
        } else {
            slideOutHorizontally(move()) { w -> forwardOffset(w, isRtl) } +
                fadeOut(tween(FADE_MS, delayMillis = EXIT_FADE_DELAY_MS, easing = LinearEasing))
        }

    /** Opening a screen: the new one comes in on top, the old one eases back a little. */
    fun push(isRtl: Boolean, reducedMotion: Boolean): ContentTransform =
        if (reducedMotion) {
            pageEnter(isRtl, true) togetherWith pageExit(isRtl, true)
        } else {
            pageEnter(isRtl, false) togetherWith
                slideOutHorizontally(move()) { w -> backwardOffset(w, isRtl) }
        }

    /**
     * Going back with the arrow or a plain back press: the reverse of [push].
     *
     * The page being closed stays drawn on top until it is gone. Compose draws the incoming
     * screen on top by default, which would cover the closing page (and hide the back preview).
     */
    fun pop(isRtl: Boolean, reducedMotion: Boolean): ContentTransform {
        val transform = if (reducedMotion) {
            pageEnter(isRtl, true) togetherWith pageExit(isRtl, true)
        } else {
            slideInHorizontally(move()) { w -> backwardOffset(w, isRtl) } togetherWith
                pageExit(isRtl, false)
        }
        return transform.apply { targetContentZIndex = CLOSING_ON_TOP_Z }
    }

    /**
     * Swapping a bar's contents in step with its page (the Settings / Archived top bar). Unlike
     * [push], the old contents fade out first: bars can be see-through, so the old title must
     * never show under the new one.
     */
    fun swap(forward: Boolean, isRtl: Boolean, reducedMotion: Boolean): ContentTransform {
        if (reducedMotion) return pageEnter(isRtl, true) togetherWith pageExit(isRtl, true)
        val sign = if (forward) 1 else -1
        val incoming = slideInHorizontally(move()) { w -> sign * forwardOffset(w, isRtl) } +
            fadeIn(tween(FADE_MS, delayMillis = FADE_MS, easing = LinearEasing))
        val outgoing = slideOutHorizontally(move()) { w -> -sign * forwardOffset(w, isRtl) } +
            fadeOut(tween(FADE_MS, easing = LinearEasing))
        return incoming togetherWith outgoing
    }

    /** Z order for the screen Back returns to: under the one that is closing. */
    const val CLOSING_ON_TOP_Z = -1f

    // ---- Back gesture preview ------------------------------------------------------------

    /** How small the page gets while the back gesture is held. */
    const val BACK_SCALE = 0.9f

    /** How far it leans toward the finger, as a share of the screen width. */
    const val BACK_LEAN_FRACTION = 0.05f

    /** Corner rounding at full preview: Material's "extra large" corner. */
    val BACK_CORNER = 28.dp

    /**
     * The preview is complete once the gesture is this far along (gesture progress runs 0 to 1
     * across the screen, and most people let go well before the middle).
     */
    const val BACK_PREVIEW_END = 0.35f

    /** After letting go, the page shrinks a bit more and fades away in this window. */
    const val BACK_LEAVE_SCALE = 0.85f
    const val BACK_FADE_START = 0.55f
    const val BACK_FADE_END = 0.9f

    /** Length of the whole back move once the finger lets go from the very start. */
    const val BACK_MS = 400

    /** Gesture progress → how far into the preview the page is (0 = full page, 1 = full preview). */
    fun backPreviewFraction(progress: Float): Float =
        (progress / BACK_PREVIEW_END).coerceIn(0f, 1f)

    /** Which way the page leans: +1 = right (swipe from the left edge), -1 = left, 0 = no lean. */
    fun backLeanDirection(swipeEdge: Int): Float = when (swipeEdge) {
        EDGE_LEFT -> 1f
        EDGE_RIGHT -> -1f
        else -> 0f
    }

    /** Same values as Android's BackEventCompat / NavigationEvent swipe edges. */
    const val EDGE_LEFT = 0
    const val EDGE_RIGHT = 1

    /** Scale curve for the page being swiped away: down to [BACK_SCALE] in the preview, then a bit more. */
    private val backScaleEasing = Easing { f ->
        val previewShare = (1f - BACK_SCALE) / (1f - BACK_LEAVE_SCALE)
        if (f <= BACK_PREVIEW_END) {
            f / BACK_PREVIEW_END * previewShare
        } else {
            previewShare + (f - BACK_PREVIEW_END) / (1f - BACK_PREVIEW_END) * (1f - previewShare)
        }
    }
    private val backLeanEasing = Easing { f -> (f / BACK_PREVIEW_END).coerceAtMost(1f) }
    private val backFadeEasing = Easing { f ->
        ((f - BACK_FADE_START) / (BACK_FADE_END - BACK_FADE_START)).coerceIn(0f, 1f)
    }
    private val backRevealEasing = CubicBezierEasing(0f, 0f, 0.2f, 1f)

    /**
     * The back gesture between screens. The gesture scrubs this move with the finger, so its
     * shape is exactly what the person feels while swiping.
     */
    fun predictivePop(isRtl: Boolean, reducedMotion: Boolean, swipeEdge: Int): ContentTransform {
        if (reducedMotion) return pop(isRtl, true)
        val lean = backLeanDirection(swipeEdge)
        val reveal = slideInHorizontally(tween(BACK_MS, easing = backRevealEasing)) { w -> backwardOffset(w, isRtl) }
        val leave = scaleOut(tween(BACK_MS, easing = backScaleEasing), targetScale = BACK_LEAVE_SCALE) +
            slideOutHorizontally(tween(BACK_MS, easing = backLeanEasing)) { w -> (w * BACK_LEAN_FRACTION * lean).roundToInt() } +
            fadeOut(tween(BACK_MS, easing = backFadeEasing))
        return (reveal togetherWith leave).apply { targetContentZIndex = CLOSING_ON_TOP_Z }
    }
}
