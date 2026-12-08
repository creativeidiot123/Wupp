package com.wa.beastclient.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import java.util.concurrent.ConcurrentHashMap

private const val ParticipantColorCount = 8

// The cache is bounded by the 360 whole-degree hues and the small set of tone pairs.
private val groupColors = ConcurrentHashMap<Pair<Int, Int>, GroupChatColors>()

@Immutable
internal data class GroupChatColors(
    val bubble: Color,
    val body: Color,
    val detail: Color,
    val accent: Color,
    val avatar: Color,
    val onAvatar: Color,
    private val isDarkBubble: Boolean
) {
    // Sender labels sit on the chat canvas, which can have a different brightness from the bubble.
    fun labelOn(background: Color): Color {
        val darker = onAvatar
        val lighter = avatar
        return when {
            contrast(darker, background) >= 4.5f -> darker
            contrast(lighter, background) >= 4.5f -> lighter
            contrast(Color.Black, background) >= contrast(Color.White, background) -> Color.Black
            else -> Color.White
        }
    }

    fun insideBubble(base: WaColors): WaColors = base.copy(
        isDark = isDarkBubble,
        incomingBubble = bubble,
        outgoingBubble = bubble,
        textPrimary = body,
        textSecondary = detail,
        accentGreen = accent,
        brightGreen = accent,
        blueTick = accent,
        antiDeleteRed = if (isDarkBubble) Color(0xFFFFB4AB) else Color(0xFF8C1D18),
        warningAmber = if (isDarkBubble) Color(0xFFFFDDB0) else Color(0xFF623E00),
        quotedBg = body.copy(alpha = 0.08f),
        elevatedBar = bubble,
        pillActiveBg = body.copy(alpha = 0.15f),
        pillActiveText = body,
        pillInactiveBg = body.copy(alpha = 0.07f),
        divider = body.copy(alpha = 0.15f)
    )
}

/** A stable hue per participant, with the theme's primary hue reserved for outgoing messages. */
internal fun groupChatColors(senderKey: String?, primary: Color, darkTheme: Boolean): GroupChatColors {
    val slot = senderKey?.let { Math.floorMod(it.hashCode(), ParticipantColorCount) + 1 } ?: 0
    val primaryHue = Hct.fromInt(primary.toArgb()).hue
    val hue = ((primaryHue + slot * (360.0 / (ParticipantColorCount + 1))) % 360).toInt()
    val bubbleTone = when {
        darkTheme && slot % 2 == 0 -> 32
        darkTheme -> 79
        slot % 2 == 0 -> 81
        else -> 90
    }

    return groupColors.computeIfAbsent(hue to bubbleTone) {
        val palette = TonalPalette.fromHueAndChroma(hue.toDouble(), 58.0)
        val darkBubble = bubbleTone < 50
        GroupChatColors(
            bubble = Color(palette.tone(bubbleTone)),
            body = Color(palette.tone(if (darkBubble) 98 else 10)),
            detail = Color(palette.tone(if (darkBubble) 86 else 30)),
            accent = Color(palette.tone(if (darkBubble) 90 else 32)),
            avatar = Color(palette.tone(80)),
            onAvatar = Color(palette.tone(26)),
            isDarkBubble = darkBubble
        )
    }
}

private fun contrast(a: Color, b: Color): Float {
    val first = a.luminance() + 0.05f
    val second = b.luminance() + 0.05f
    return maxOf(first, second) / minOf(first, second)
}
