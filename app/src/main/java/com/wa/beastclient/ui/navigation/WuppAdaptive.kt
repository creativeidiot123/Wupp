package com.wa.beastclient.ui.navigation

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

/**
 * Wide windows (phone landscape, unfolded foldables, tablets) show the chat list and the open
 * chat side by side. Everything here is layout only; nothing talks to WhatsApp.
 */
object WuppAdaptive {
    /** The list pane takes this share of the window, kept between [MIN_LIST_DP] and [MAX_LIST_DP]. */
    const val LIST_FRACTION = 0.42f
    const val MIN_LIST_DP = 300f
    const val MAX_LIST_DP = 400f

    /** A window shorter than this (a phone on its side) gets the folded, short headers. */
    const val COMPACT_HEIGHT_DP = 480f

    /** Width of the chat list pane for a window [windowWidthDp] wide. */
    fun listPaneWidthDp(windowWidthDp: Float): Float =
        (windowWidthDp * LIST_FRACTION).coerceIn(MIN_LIST_DP, MAX_LIST_DP)
}

/** The chat open in the side pane, so its row in the list can be marked. Null in one-pane layouts. */
val LocalWuppOpenChatJid = compositionLocalOf<String?> { null }

/** Width of the pane the chat screen is drawn in, in dp (the whole window in one-pane layouts). */
val LocalWuppChatPaneWidthDp = compositionLocalOf { 0f }

/**
 * Two panes from 600 dp wide (Material's "medium" width), the list pane about 42% of the window,
 * and no gap between the panes. Folds keep both panes off the hinge.
 */
@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun rememberWuppPaneDirective(): PaneScaffoldDirective {
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val density = LocalDensity.current
    val windowWidthDp = with(density) { LocalWindowInfo.current.containerSize.width.toDp().value }
    return remember(adaptiveInfo, windowWidthDp) {
        calculatePaneScaffoldDirectiveWithTwoPanesOnMediumWidth(adaptiveInfo).copy(
            horizontalPartitionSpacerSize = 0.dp,
            defaultPanePreferredWidth = WuppAdaptive.listPaneWidthDp(windowWidthDp).dp
        )
    }
}

/** True when the window is short, like a phone turned on its side. */
@Composable
fun isWuppCompactHeight(): Boolean {
    val density = LocalDensity.current
    val heightPx = LocalWindowInfo.current.containerSize.height
    return heightPx > 0 && with(density) { heightPx.toDp().value } < WuppAdaptive.COMPACT_HEIGHT_DP
}
