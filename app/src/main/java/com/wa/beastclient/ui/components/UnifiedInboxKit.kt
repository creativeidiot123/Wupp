package com.wa.beastclient.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wa.beastclient.R
import com.wa.beastclient.domain.accounts.WuppAccount
import com.wa.beastclient.domain.accounts.UnifiedJid
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.WuppTextSize

/** One connected account as the unified inbox shows it. */
@Immutable
data class UnifiedAccountBadge(
    val accountId: String,
    val label: String,
    /** The account's inbox color: the one picked in the account sheet, or the automatic one. */
    val color: Color,
    /** True for the account this screen belongs to. */
    val isThisAccount: Boolean
) {
    val initial: String
        get() = label.trim().firstOrNull { it.isLetterOrDigit() }?.uppercaseChar()?.toString() ?: "#"
}

/** What chat rows need to know about the unified inbox. Empty when only one account is connected. */
@Immutable
data class UnifiedInboxUi(
    val badges: Map<String, UnifiedAccountBadge> = emptyMap(),
    val thisAccountId: String = "",
    /** Account the list is narrowed to, or null for all. */
    val filter: String? = null,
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

/** [account]'s inbox color: the picked one, else the automatic one for its [listIndex]. */
fun accountInboxColor(account: WuppAccount, listIndex: Int): Color =
    account.color?.let { Color(it) } ?: accountBadgeColor(listIndex)

/**
 * Thin rounded line on the row's start edge (left, or right in RTL) that marks a chat from
 * another account in the unified inbox. Drawn over the row's background, under its content,
 * so it takes no layout space and never moves the avatar or text.
 */
fun Modifier.accountEdgeStripe(color: Color, thickness: Dp = 3.dp, heightFraction: Float = 0.5f): Modifier =
    drawBehind {
        val w = thickness.toPx()
        val h = size.height * heightFraction
        // Half of the pill hangs past the edge and is clipped by the row, so the line looks
        // attached to the edge with a rounded inner end.
        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else -w
        drawRoundRect(
            color = color,
            topLeft = Offset(x, (size.height - h) / 2f),
            size = Size(w * 2f, h),
            cornerRadius = CornerRadius(w, w)
        )
    }

/** Small round letter badge for an account; sits on a chat avatar's corner. */
@Composable
fun AccountBadgeDot(
    badge: UnifiedAccountBadge,
    size: Dp = 18.dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalWaColors.current
    val description = stringResource(R.string.unified_account_badge_description, badge.label)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(badge.color)
            .border(2.dp, colors.appSurface, CircleShape)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = badge.initial,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.5f).sp,
            maxLines = 1
        )
    }
}

/**
 * One chip per connected account under the filter chips. Tapping a chip shows only that
 * account's chats; tapping it again shows every account.
 */
@Composable
fun AccountFilterChip(
    badge: UnifiedAccountBadge,
    selected: Boolean,
    accent: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val colors = LocalWaColors.current
    val bg by animateColorAsState(
        targetValue = if (selected) accent.copy(alpha = 0.18f) else Color.Transparent,
        animationSpec = if (reducedMotion) androidx.compose.animation.core.tween(0) else MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "account_chip_bg"
    )
    val border = if (selected) accent.copy(alpha = 0.55f) else colors.textSecondary.copy(alpha = 0.28f)
    val shape = RoundedCornerShape(if (selected) 12.dp else 20.dp)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, border, shape)
            .clickable(onClick = onClick)
            .padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        AccountBadgeDot(badge = badge, size = 18.dp)
        Text(
            text = badge.label,
            fontSize = WuppTextSize.BodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) accent else colors.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.widthIn(max = 160.dp)
        )
    }
}
