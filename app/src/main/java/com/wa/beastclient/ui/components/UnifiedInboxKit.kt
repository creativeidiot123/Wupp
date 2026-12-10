package com.wa.beastclient.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.domain.accounts.ACCOUNT_COLOR_NONE
import com.wa.beastclient.domain.accounts.UnifiedJid
import com.wa.beastclient.domain.accounts.WuppAccount
import com.wa.beastclient.ui.theme.LocalWaColors

/** One connected account as the unified inbox shows it. */
@Immutable
data class UnifiedAccountBadge(
    val accountId: String,
    val label: String,
    /**
     * The account's inbox color: the picked color, the automatic color, or null when the user
     * chose "No color" so its chats show no edge color.
     */
    val color: Color?
) {
    val initial: String
        get() = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
}

/** What chat rows and filters need to know about the unified inbox. Empty when only one account is connected. */
@Immutable
data class UnifiedInboxUi(
    val badges: Map<String, UnifiedAccountBadge> = emptyMap(),
    val thisAccountId: String = "",
    /** Account the list is narrowed to, or null for all. */
    val filter: String? = null,
    /** Accounts that currently have unread chats, for the new-message dot on account filters. */
    val unreadAccountIds: Set<String> = emptySet(),
    val onToggleFilter: (String) -> Unit = {}
) {
    val active: Boolean get() = badges.size > 1

    /** The badge for a home row: tagged rows belong to another account, plain rows to this one. */
    fun badgeFor(rowJid: String): UnifiedAccountBadge? {
        if (!active) return null
        val other = UnifiedJid.accountOf(rowJid)
        return badges[other ?: thisAccountId]
    }
}

val LocalUnifiedInbox = compositionLocalOf { UnifiedInboxUi() }

/**
 * Account colors: Material tonal hues that read on both light and dark surfaces. Plain colors,
 * no artwork, so nothing here comes from WhatsApp.
 */
val AccountPalette = listOf(
    Color(0xFF1E88E5),
    Color(0xFFE53935),
    Color(0xFF8E24AA),
    Color(0xFFF4511E),
    Color(0xFF00897B),
    Color(0xFF6D4C41),
    Color(0xFFD81B60),
    Color(0xFF3949AB)
)

fun accountBadgeColor(colorIndex: Int): Color = AccountPalette[Math.floorMod(colorIndex, AccountPalette.size)]

/**
 * [account]'s inbox color: null if explicitly set to [ACCOUNT_COLOR_NONE], the picked color if
 * set, otherwise the automatic color for its [listIndex].
 */
fun accountInboxColorOrNull(account: WuppAccount, listIndex: Int): Color? = when (account.color) {
    ACCOUNT_COLOR_NONE -> null
    null -> accountBadgeColor(listIndex)
    else -> Color(account.color)
}

/**
 * Soft faded gradient glow + tapered edge accent along the row's start edge (left, or right in
 * RTL) marking which account a chat belongs to in the unified inbox. Drawn behind row content so
 * it takes no layout space and conforms to the row's rounded shape clip.
 */
fun Modifier.accountEdgeStripe(
    color: Color,
    thickness: Dp = 3.dp,
    glowWidth: Dp = 44.dp
): Modifier = drawBehind {
    val isRtl = layoutDirection == LayoutDirection.Rtl
    val fadeW = glowWidth.toPx().coerceAtMost(size.width * 0.28f)
    if (fadeW > 0f) {
        val glowBrush = Brush.horizontalGradient(
            colorStops = arrayOf(
                0.0f to color.copy(alpha = 0.22f),
                0.38f to color.copy(alpha = 0.08f),
                1.0f to Color.Transparent
            ),
            startX = if (isRtl) size.width else 0f,
            endX = if (isRtl) size.width - fadeW else fadeW
        )
        drawRect(
            brush = glowBrush,
            topLeft = Offset(if (isRtl) size.width - fadeW else 0f, 0f),
            size = Size(fadeW, size.height)
        )
    }

    val barW = thickness.toPx()
    val barH = size.height * 0.64f
    val barTop = (size.height - barH) / 2f
    val barX = if (isRtl) size.width - barW else 0f
    val barBrush = Brush.verticalGradient(
        colorStops = arrayOf(
            0.0f to color.copy(alpha = 0.0f),
            0.22f to color.copy(alpha = 0.82f),
            0.78f to color.copy(alpha = 0.82f),
            1.0f to color.copy(alpha = 0.0f)
        ),
        startY = barTop,
        endY = barTop + barH
    )
    drawRoundRect(
        brush = barBrush,
        topLeft = Offset(barX, barTop),
        size = Size(barW, barH),
        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
    )
}

/** Small round letter badge for an account; used where a compact indicator is needed. */
@Composable
fun AccountBadgeDot(
    badge: UnifiedAccountBadge,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val fill = badge.color ?: colors.pillInactiveBg
    val fg = if (badge.color != null) Color.White else colors.textPrimary
    val description = stringResource(R.string.unified_account_badge_description, badge.label)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(fill)
            .border(2.dp, colors.appSurface, CircleShape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = badge.initial,
            color = fg,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.5f).sp,
            maxLines = 1
        )
    }
}
