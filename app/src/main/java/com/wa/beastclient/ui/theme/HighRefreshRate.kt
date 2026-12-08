package com.wa.beastclient.ui.theme

import android.app.Activity
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Velocity

/** Plain description of a display mode, so the choice below can be tested without Android. */
data class DisplayModeInfo(
    val id: Int,
    val width: Int,
    val height: Int,
    val refreshRate: Float
)

/**
 * Picks the mode with the same resolution as [current] and the highest refresh rate.
 * Returns null when nothing is better than the current mode (so we leave the system alone).
 */
fun pickHighestRefreshMode(current: DisplayModeInfo, modes: List<DisplayModeInfo>): DisplayModeInfo? {
    val best = modes
        .filter { it.width == current.width && it.height == current.height }
        .maxByOrNull { it.refreshRate }
        ?: return null
    return best.takeIf { it.refreshRate > current.refreshRate + 0.5f && it.id != current.id }
}

/**
 * True when a previously stored preferred mode no longer fits the current display size
 * (for example after a resolution change), so it should be cleared.
 */
fun shouldClearStoredMode(current: DisplayModeInfo, storedModeId: Int, modes: List<DisplayModeInfo>): Boolean {
    if (storedModeId == 0) return false
    val stored = modes.firstOrNull { it.id == storedModeId } ?: return true
    return stored.width != current.width || stored.height != current.height
}

/**
 * The top refresh rate among [modes] at [current]'s resolution, or 0 when the screen can't go
 * past 60 Hz (nothing worth asking for).
 */
fun pickTopRefreshRate(current: DisplayModeInfo, modes: List<DisplayModeInfo>): Float {
    val best = modes
        .filter { it.width == current.width && it.height == current.height }
        .maxOfOrNull { it.refreshRate }
        ?: 0f
    return if (best > 61f) best else 0f
}

/** The current display mode and all modes the screen offers, or null if they can't be read. */
private fun readDisplayModes(activity: Activity): Pair<DisplayModeInfo, List<DisplayModeInfo>>? {
    @Suppress("DEPRECATION")
    val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        activity.display
    } else {
        activity.windowManager.defaultDisplay
    } ?: return null
    val toInfo = { m: android.view.Display.Mode ->
        DisplayModeInfo(m.modeId, m.physicalWidth, m.physicalHeight, m.refreshRate)
    }
    return toInfo(display.mode) to display.supportedModes.map(toInfo)
}

/** The screen's top refresh rate at its current resolution (120 on a 120 Hz phone), or 0. */
fun topRefreshRate(activity: Activity): Float = runCatching {
    readDisplayModes(activity)?.let { (current, all) -> pickTopRefreshRate(current, all) } ?: 0f
}.getOrDefault(0f)

/**
 * A scroll watcher for the app's root: while any list or pager under it is dragged or flung,
 * it asks Android to draw at [frameRate] (the screen's top rate), and lets go just after.
 *
 * Why: on Android 15+ Compose asks for the "high" frame-rate category while things move, and
 * many phones map that to 90 fps even on a 120 Hz screen (OnePlus does). An exact rate wins over
 * the category. Idle screens and small animations (typing dots) keep the phone's own rate.
 *
 * It only watches scrolling and never consumes any. Pass 0 (or run on Android 14 or older) to
 * get a watcher that does nothing.
 */
@Composable
fun rememberScrollFrameRateBoost(frameRate: Float): NestedScrollConnection {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM || frameRate <= 0f) {
        return remember { object : NestedScrollConnection {} }
    }
    val view = LocalView.current
    val boost = remember(view, frameRate) { ScrollFrameRateBoost(view, frameRate) }
    DisposableEffect(boost) {
        onDispose { boost.release() }
    }
    return boost
}

/**
 * Sets the Compose view's own requested frame rate. Compose writes the same property only when
 * a layer asks for an exact rate (Modifier.preferredFrameRate), which Wupp doesn't use; its
 * category votes go through a separate helper view, so the two don't clash.
 */
@RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
private class ScrollFrameRateBoost(
    private val view: View,
    private val frameRate: Float
) : NestedScrollConnection {
    private var boosted = false
    private val releaseRunnable = Runnable { release() }

    /** Turns the boost on and (re)starts the timer that turns it off. */
    private fun boost(releaseAfterMs: Long) {
        if (!boosted) {
            boosted = true
            view.requestedFrameRate = frameRate
        }
        view.removeCallbacks(releaseRunnable)
        view.postDelayed(releaseRunnable, releaseAfterMs)
    }

    fun release() {
        view.removeCallbacks(releaseRunnable)
        if (boosted) {
            boosted = false
            view.requestedFrameRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
        }
    }

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (available != Offset.Zero) boost(SCROLL_BOOST_HOLD_MS)
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        boost(SCROLL_BOOST_HOLD_MS)
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        boost(SCROLL_BOOST_SETTLE_MS)
        return Velocity.Zero
    }
}

/**
 * How long the boost outlasts the last scroll step. A fling sends a step every frame, so this
 * only matters when no fling end arrives (a cancelled gesture): the boost still turns off.
 */
private const val SCROLL_BOOST_HOLD_MS = 400L

/** How long it stays on after a fling ends, so the last settling frames still run at full rate. */
private const val SCROLL_BOOST_SETTLE_MS = 150L

/**
 * Asks the system to run this window at the highest refresh rate the screen supports at its
 * current resolution. When [enabled] is false the system default is restored.
 */
fun applyHighRefreshRate(activity: Activity, enabled: Boolean) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
    runCatching {
        val window = activity.window
        val attrs = window.attributes
        if (!enabled) {
            if (attrs.preferredDisplayModeId != 0) {
                attrs.preferredDisplayModeId = 0
                window.attributes = attrs
            }
            return
        }
        val (current, all) = readDisplayModes(activity) ?: return
        val target = pickHighestRefreshMode(current, all)
        if (target == null) {
            if (shouldClearStoredMode(current, attrs.preferredDisplayModeId, all)) {
                attrs.preferredDisplayModeId = 0
                window.attributes = attrs
            }
            return
        }
        if (attrs.preferredDisplayModeId != target.id) {
            attrs.preferredDisplayModeId = target.id
            window.attributes = attrs
        }
    }
}
