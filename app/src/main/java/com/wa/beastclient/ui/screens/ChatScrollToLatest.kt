package com.wa.beastclient.ui.screens

import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.lazy.LazyLayoutScrollScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.exp
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive

private const val MIN_SNAP_TARGET_ITEMS = 8
private const val MAX_SNAP_TARGET_ITEMS = 12
private const val MIN_SNAP_THRESHOLD_ITEMS = 14
internal const val SPRING_OMEGA = 15f
internal const val SNAP_INITIAL_VELOCITY_FACTOR = 0.45f
private const val FIRST_FRAME_DT_SEC = 1f / 120f
private const val MIN_FRAME_DT_SEC = 0.001f
private const val MAX_FRAME_DT_SEC = 0.05f
private const val MAX_SCROLL_DURATION_SEC = 2.5f

/** One integration step of a critically damped spring toward 0 remaining distance. */
internal data class SpringStep(val delta: Float, val nextVelocity: Float)

/**
 * Analytical step for `x'' + 2 * omega * x' + omega^2 * x = 0` where `x` is [remainingPx]
 * and `-x'` is the positive approach speed [velocityPxPerSec].
 */
internal fun stepCriticallyDampedSpring(
    remainingPx: Float,
    velocityPxPerSec: Float,
    dtSec: Float,
    omega: Float = SPRING_OMEGA
): SpringStep {
    if (remainingPx <= 0f || dtSec <= 0f) return SpringStep(0f, 0f)
    val expTerm = exp((-omega * dtSec).toDouble()).toFloat()
    val c2 = omega * remainingPx - velocityPxPerSec
    val nextRemaining = (remainingPx + c2 * dtSec) * expTerm
    val nextVelocity = ((velocityPxPerSec + omega * c2 * dtSec) * expTerm).coerceAtLeast(0f)
    val delta = (remainingPx - nextRemaining).coerceAtLeast(0f)
    return SpringStep(delta = delta, nextVelocity = nextVelocity)
}

/**
 * When far up in chat history, returns a close pre-scroll index just above the viewport so
 * the glide covers a bounded distance without composing dozens of offscreen message rows.
 * Returns null when already near the newest messages.
 */
internal fun computePreScrollTarget(
    firstVisibleItemIndex: Int,
    visibleRealRows: Int,
    totalItems: Int
): Int? {
    if (totalItems <= 0) return null
    val snapTarget = maxOf(MIN_SNAP_TARGET_ITEMS, visibleRealRows + 2)
        .coerceAtMost(MAX_SNAP_TARGET_ITEMS)
        .coerceAtMost((totalItems - 1).coerceAtLeast(0))
    val snapThreshold = maxOf(MIN_SNAP_THRESHOLD_ITEMS, snapTarget + 4)
    return if (firstVisibleItemIndex > snapThreshold) snapTarget else null
}

private fun LazyListState.remainingDistanceToLatestPx(
    minRowEstimatePx: Float,
    maxRowEstimatePx: Float,
    defaultRowEstimatePx: Float
): Pair<Boolean, Float> {
    val info = layoutInfo
    val visible = info.visibleItemsInfo
    val itemZero = visible.firstOrNull { it.index == 0 }
    if (itemZero != null) {
        return true to (-itemZero.offset).coerceAtLeast(0).toFloat()
    }
    var sum = 0
    var count = 0
    for (item in visible) {
        if (item.size > 0) {
            sum += item.size
            count++
        }
    }
    val avgRowSize = (if (count > 0) sum.toFloat() / count else defaultRowEstimatePx)
        .coerceIn(minRowEstimatePx, maxRowEstimatePx)
    val remaining = firstVisibleItemScrollOffset + firstVisibleItemIndex * avgRowSize
    return false to remaining.coerceAtLeast(0f)
}

/**
 * Smoothly scrolls a `reverseLayout = true` chat list down to index 0 using a single-session
 * critically damped spring glide. Avoids Compose's default `animateScrollToItem(0)` loop
 * restarts and mid-scroll variable-height velocity snaps.
 */
internal suspend fun LazyListState.smoothScrollToLatest(density: Density) {
    if (firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) return

    val minRowEstimatePx = with(density) { 48.dp.toPx() }
    val maxRowEstimatePx = with(density) { 140.dp.toPx() }
    val defaultRowEstimatePx = with(density) { 72.dp.toPx() }
    val settleThresholdPx = with(density) { 1.dp.toPx() }.coerceAtLeast(2f)

    scroll(MutatePriority.Default) {
        val lazyScope = LazyLayoutScrollScope(this@smoothScrollToLatest, this)
        val totalItems = lazyScope.itemCount
        if (totalItems <= 0) return@scroll
        if (currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
            lazyScope.snapToItem(0, 0)
            return@scroll
        }

        val visibleRealRows = layoutInfo.visibleItemsInfo.count { it.size > 0 }
        val snapTarget = computePreScrollTarget(
            firstVisibleItemIndex = firstVisibleItemIndex,
            visibleRealRows = visibleRealRows,
            totalItems = totalItems
        )
        if (snapTarget != null) {
            lazyScope.snapToItem(snapTarget, 0)
        }

        val (_, initialRemaining) = remainingDistanceToLatestPx(
            minRowEstimatePx = minRowEstimatePx,
            maxRowEstimatePx = maxRowEstimatePx,
            defaultRowEstimatePx = defaultRowEstimatePx
        )
        if (initialRemaining <= 0f) {
            if (firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0) {
                lazyScope.snapToItem(0, 0)
            }
            return@scroll
        }

        var velocityPxPerSec = if (snapTarget != null) {
            initialRemaining * SPRING_OMEGA * SNAP_INITIAL_VELOCITY_FACTOR
        } else {
            0f
        }
        var lastFrameNanos = 0L
        var elapsedSec = 0f

        while (currentCoroutineContext().isActive) {
            val dt = withFrameNanos { frameNanos ->
                if (lastFrameNanos == 0L) {
                    lastFrameNanos = frameNanos
                    FIRST_FRAME_DT_SEC
                } else {
                    val deltaSec = (frameNanos - lastFrameNanos) / 1_000_000_000f
                    lastFrameNanos = frameNanos
                    deltaSec.coerceIn(MIN_FRAME_DT_SEC, MAX_FRAME_DT_SEC)
                }
            }
            elapsedSec += dt

            val (itemZeroVisible, remainingPx) = remainingDistanceToLatestPx(
                minRowEstimatePx = minRowEstimatePx,
                maxRowEstimatePx = maxRowEstimatePx,
                defaultRowEstimatePx = defaultRowEstimatePx
            )
            if (remainingPx <= 0f) break
            if (itemZeroVisible && remainingPx <= settleThresholdPx) {
                scrollBy(-remainingPx)
                break
            }
            if (elapsedSec >= MAX_SCROLL_DURATION_SEC) break

            val springStep = stepCriticallyDampedSpring(
                remainingPx = remainingPx,
                velocityPxPerSec = velocityPxPerSec,
                dtSec = dt
            )
            val step = if (itemZeroVisible) {
                springStep.delta.coerceAtMost(remainingPx)
            } else {
                springStep.delta
            }
            if (step > 0f) {
                val consumed = scrollBy(-step)
                val moved = abs(consumed)
                if (step >= 1f && moved < 0.01f) break
                if (itemZeroVisible && firstVisibleItemIndex == 0 && firstVisibleItemScrollOffset == 0) {
                    break
                }
            }
            velocityPxPerSec = springStep.nextVelocity
        }

        if (currentCoroutineContext().isActive &&
            (firstVisibleItemIndex != 0 || firstVisibleItemScrollOffset != 0)
        ) {
            lazyScope.snapToItem(0, 0)
        }
    }
}
