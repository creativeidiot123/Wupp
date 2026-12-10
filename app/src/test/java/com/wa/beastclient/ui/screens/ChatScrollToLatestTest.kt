package com.wa.beastclient.ui.screens

import android.app.Application
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChatScrollToLatestTest {

    @get:Rule
    val composeRule = createComposeRule()

    // ---- Pure spring & pre-scroll math ----

    @Test
    fun criticallyDampedSpringMonotonicallyApproachesZeroWithoutOvershoot() {
        for (initialVelocityFactor in listOf(0f, SNAP_INITIAL_VELOCITY_FACTOR)) {
            var remaining = 1200f
            var velocity = remaining * SPRING_OMEGA * initialVelocityFactor
            val dt = 1f / 60f
            repeat(120) { stepIdx ->
                val step = stepCriticallyDampedSpring(remaining, velocity, dt)
                assertTrue("step $stepIdx delta should be >= 0 (was ${step.delta})", step.delta >= 0f)
                assertTrue(
                    "step $stepIdx should not overshoot (delta=${step.delta}, remaining=$remaining)",
                    step.delta <= remaining + 1e-3f
                )
                remaining -= step.delta
                velocity = step.nextVelocity
                assertTrue("velocity should stay >= 0", velocity >= 0f)
            }
            assertTrue("spring should settle near 0 (remaining=$remaining)", remaining < 0.5f)
        }
    }

    @Test
    fun computePreScrollTargetRespectsNearAndFarThresholds() {
        assertNull(computePreScrollTarget(firstVisibleItemIndex = 0, visibleRealRows = 6, totalItems = 100))
        assertNull(computePreScrollTarget(firstVisibleItemIndex = 6, visibleRealRows = 6, totalItems = 100))
        assertNull(computePreScrollTarget(firstVisibleItemIndex = 14, visibleRealRows = 6, totalItems = 100))

        val target = computePreScrollTarget(firstVisibleItemIndex = 45, visibleRealRows = 6, totalItems = 100)
        assertEquals(8, target)

        val clampedMax = computePreScrollTarget(firstVisibleItemIndex = 60, visibleRealRows = 20, totalItems = 100)
        assertEquals(12, clampedMax)

        val clampedTotal = computePreScrollTarget(firstVisibleItemIndex = 20, visibleRealRows = 6, totalItems = 7)
        assertEquals(6, clampedTotal)
    }

    // ---- Real LazyColumn(reverseLayout = true) tests ----

    private lateinit var state: LazyListState
    private lateinit var keeper: ReadingPositionKeeper
    private lateinit var scope: CoroutineScope
    private lateinit var density: Density
    private val heights = mutableStateMapOf<Int, Dp>()

    private fun setupChatList(rowHeights: List<Dp>) {
        heights.clear()
        rowHeights.forEachIndexed { idx, h -> heights[idx] = h }
        composeRule.setContent {
            state = rememberLazyListState()
            scope = rememberCoroutineScope()
            density = LocalDensity.current
            keeper = remember { ReadingPositionKeeper(state, pinnedSlopPx = 4) }
            LaunchedEffect(keeper) {
                snapshotFlow { keeper.shiftPx }.collect { if (it != 0f) keeper.settle() }
            }
            LazyColumn(
                state = state,
                reverseLayout = true,
                modifier = Modifier
                    .height(400.dp)
                    .fillMaxWidth()
                    .testTag("list")
                    .drawReadingShift(keeper)
            ) {
                items(count = rowHeights.size, key = { it }) { index ->
                    val h = heights.getValue(index)
                    if (h > 0.dp) {
                        Column(Modifier.reportRowHeight(keeper, index, index).fillMaxWidth()) {
                            Box(Modifier.height(1.dp).fillMaxWidth().testTag("top$index"))
                            Box(Modifier.height(h - 1.dp).fillMaxWidth())
                        }
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun scrollPositionScore(): Pair<Int, Int> =
        state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset

    private fun assertNotMovedBackward(prev: Pair<Int, Int>, curr: Pair<Int, Int>, frame: Int) {
        val movedBackward = curr.first > prev.first ||
            (curr.first == prev.first && curr.second > prev.second)
        assertTrue(
            "Frame $frame moved backward from $prev to $curr",
            !movedBackward
        )
    }

    @Test
    fun closeScrollOnVariableHeightsGlidesMonotonicallyToLatest() {
        val rowHeights = listOf(90.dp, 220.dp, 60.dp, 180.dp, 75.dp, 160.dp, 110.dp, 140.dp, 80.dp, 120.dp)
        setupChatList(rowHeights)

        composeRule.runOnIdle { runBlocking { state.scrollToItem(6, 40) } }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        lateinit var job: Job
        composeRule.runOnUiThread {
            job = scope.launch {
                keeper.withoutCorrection {
                    state.smoothScrollToLatest(density)
                }
            }
        }

        var prev = scrollPositionScore()
        var frames = 0
        while (job.isActive && frames < 240) {
            composeRule.mainClock.advanceTimeByFrame()
            val curr = scrollPositionScore()
            assertNotMovedBackward(prev, curr, frames)
            prev = curr
            frames++
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
    }

    @Test
    fun farScrollWithTallAndFoldedRowsSnapsNearBottomAndGlidesToLatest() {
        val rowHeights = List(60) { idx ->
            when {
                idx % 7 == 3 -> 0.dp
                idx % 5 == 0 -> 200.dp
                else -> 76.dp
            }
        }
        setupChatList(rowHeights)

        composeRule.runOnIdle { runBlocking { state.scrollToItem(48, 25) } }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        lateinit var job: Job
        composeRule.runOnUiThread {
            job = scope.launch {
                keeper.withoutCorrection {
                    state.smoothScrollToLatest(density)
                }
            }
        }

        // First frame after snap should jump close to bottom without composing all 48 items.
        composeRule.mainClock.advanceTimeByFrame()
        var prev = scrollPositionScore()
        assertTrue(
            "Expected pre-scroll snap near bottom, got index=${prev.first}",
            prev.first <= 12
        )

        var frames = 1
        while (job.isActive && frames < 240) {
            composeRule.mainClock.advanceTimeByFrame()
            val curr = scrollPositionScore()
            assertNotMovedBackward(prev, curr, frames)
            prev = curr
            frames++
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
    }

    @Test
    fun tallSingleMessageGlidesSmoothlyWithoutSnapping() {
        val rowHeights = listOf(1200.dp, 100.dp, 100.dp, 100.dp)
        setupChatList(rowHeights)

        val scrollAmountPx = with(density) { 600.dp.toPx() }
        composeRule.runOnIdle { runBlocking { state.scrollBy(scrollAmountPx) } }
        composeRule.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        val initialOffset = state.firstVisibleItemScrollOffset
        assertTrue(initialOffset > 200)

        composeRule.mainClock.autoAdvance = false
        lateinit var job: Job
        composeRule.runOnUiThread {
            job = scope.launch {
                keeper.withoutCorrection {
                    state.smoothScrollToLatest(density)
                }
            }
        }

        // Frame 1 should still be gliding, not instantaneously snapped to 0.
        composeRule.mainClock.advanceTimeByFrame()
        assertTrue(state.firstVisibleItemScrollOffset > 0)

        var prev = scrollPositionScore()
        var frames = 1
        while (job.isActive && frames < 240) {
            composeRule.mainClock.advanceTimeByFrame()
            val curr = scrollPositionScore()
            assertNotMovedBackward(prev, curr, frames)
            prev = curr
            frames++
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)
    }

    @Test
    fun withoutCorrectionSuppressesReadingShiftDuringScrollAndRestoresItAfter() {
        val rowHeights = listOf(900.dp, 100.dp, 100.dp, 100.dp, 100.dp)
        setupChatList(rowHeights)

        composeRule.runOnIdle { runBlocking { state.scrollBy(250f) } }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        lateinit var job: Job
        composeRule.runOnUiThread {
            job = scope.launch {
                keeper.withoutCorrection {
                    heights[0] = 1050.dp
                    state.smoothScrollToLatest(density)
                }
            }
        }

        var frames = 0
        while (job.isActive && frames < 240) {
            composeRule.mainClock.advanceTimeByFrame()
            assertEquals(0f, keeper.shiftPx, 0.01f)
            frames++
        }

        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(0, state.firstVisibleItemScrollOffset)

        // After withoutCorrection exits, reading correction works normally again.
        composeRule.runOnIdle { runBlocking { state.scrollBy(200f) } }
        composeRule.waitForIdle()
        val before = composeRule.onNodeWithTag("top0").getUnclippedBoundsInRoot().top.value
        composeRule.runOnIdle { heights[0] = 1200.dp }
        composeRule.waitForIdle()
        assertEquals(before, composeRule.onNodeWithTag("top0").getUnclippedBoundsInRoot().top.value, 1f)
    }

    @Test
    fun userTouchCancelsScrollWithoutSnappingToZero() {
        val rowHeights = List(20) { 120.dp }
        setupChatList(rowHeights)

        composeRule.runOnIdle { runBlocking { state.scrollToItem(10, 0) } }
        composeRule.waitForIdle()

        composeRule.mainClock.autoAdvance = false
        lateinit var job: Job
        composeRule.runOnUiThread {
            job = scope.launch {
                keeper.withoutCorrection {
                    state.smoothScrollToLatest(density)
                }
            }
        }

        repeat(3) {
            composeRule.mainClock.advanceTimeByFrame()
        }
        assertTrue("scroll job should still be mid-glide", job.isActive)

        // User starts dragging upward (toward older messages): cancels the glide and must NOT snap to (0, 0).
        composeRule.onNodeWithTag("list").performTouchInput {
            down(center)
            moveBy(Offset(0f, 120f))
        }
        composeRule.mainClock.advanceTimeByFrame()
        composeRule.onNodeWithTag("list").performTouchInput { up() }
        composeRule.mainClock.autoAdvance = true
        composeRule.waitForIdle()

        assertTrue("scroll job should be cancelled on user touch", job.isCancelled || !job.isActive)
        assertTrue(
            "should not snap to (0, 0) after user interruption",
            state.firstVisibleItemIndex > 0 || state.firstVisibleItemScrollOffset > 0
        )
    }
}
