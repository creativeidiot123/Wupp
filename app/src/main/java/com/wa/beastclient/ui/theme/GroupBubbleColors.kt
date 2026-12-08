package com.wa.beastclient.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import java.util.concurrent.ConcurrentHashMap

/**
 * The colours of one bright group-chat bubble: its fill, the ink on it, and a deeper accent
 * of the same hue for names, links, read ticks and the voice-note play button.
 */
@Immutable
data class VividBubbleTint(
    val container: Color,
    /** Body text. */
    val ink: Color,
    /** Times, delivered ticks and other quiet text: a soft, nearly neutral grey. */
    val inkVariant: Color,
    /** Sender name, links, mentions, read ticks, the quote bar, the selection outline and the play button. */
    val accent: Color,
    /** A step deeper than [container], for code blocks and unpicked poll options. */
    val containerHigh: Color,
    /** Two steps deeper, for picked poll options. */
    val containerHighest: Color
) {
    /** Use the sender's hue when it reads against the chat canvas. */
    fun labelOn(background: Color): Color {
        val light = background.luminance()
        val backgroundLuminance = light + 0.05f
        for (color in listOf(accent, container)) {
            val foregroundLuminance = color.luminance() + 0.05f
            val contrast = maxOf(foregroundLuminance, backgroundLuminance) /
                minOf(foregroundLuminance, backgroundLuminance)
            if (contrast >= 4.5f) return color
        }
        return if (light >= 0.179f) Color.Black else Color.White
    }
}

/** The tint of the bubble being drawn, or null when the bubble uses the theme's own colours. */
val LocalVividBubbleTint = staticCompositionLocalOf<VividBubbleTint?> { null }

/** How many sender colours a group spreads across the colour wheel. */
internal const val GROUP_SENDER_HUE_SLOTS = 8

/**
 * Sender hues sit this far apart around the wheel. Slot 0 (your own colour) is never used for
 * someone else, so other people's bubbles always look different from yours.
 */
private const val GROUP_SENDER_HUE_STEP = 360.0 / (GROUP_SENDER_HUE_SLOTS + 1)

/** High enough that every hue reads as a colour, not a grey; HCT clips it to what each hue can show. */
private const val VIVID_CHROMA = 48.0

/** Keyed by whole-degree hue and light/dark, so it can never hold more than 720 small entries. */
private val tintCache = ConcurrentHashMap<Int, VividBubbleTint>()

/**
 * Bright bubble colours for one hue. Like the stock Material 3 Expressive messages app, the
 * bubble stays a light tone in dark mode too (tone 80 instead of tone 30), so group chats
 * keep their colour on a dark or pure black background. The ink is always dark.
 */
internal fun vividBubbleTint(hue: Double, isDarkTheme: Boolean): VividBubbleTint {
    val wholeHue = Math.floorMod(hue.toInt(), 360)
    return tintCache.getOrPut(wholeHue * 2 + if (isDarkTheme) 1 else 0) {
        val palette = TonalPalette.fromHueAndChroma(wholeHue.toDouble(), VIVID_CHROMA)
        val quiet = TonalPalette.fromHueAndChroma(wholeHue.toDouble(), 10.0)
        val containerTone = if (isDarkTheme) 80 else 87
        VividBubbleTint(
            container = Color(palette.tone(containerTone)),
            ink = Color(palette.tone(10)),
            inkVariant = Color(quiet.tone(30)),
            accent = Color(palette.tone(35)),
            containerHigh = Color(palette.tone(containerTone - 7)),
            containerHighest = Color(palette.tone(containerTone - 14))
        )
    }
}

/** Which of the [GROUP_SENDER_HUE_SLOTS] colours a sender gets; the same person always gets the same one. */
internal fun groupSenderHueSlot(senderKey: String): Int =
    Math.floorMod(senderKey.hashCode(), GROUP_SENDER_HUE_SLOTS)

/** The hue for a sender, turned away from the theme's own hue so it never matches your bubbles. */
internal fun groupSenderHue(senderKey: String, themePrimary: Color): Double {
    val baseHue = Hct.fromInt(themePrimary.toArgb()).hue
    return (baseHue + GROUP_SENDER_HUE_STEP * (groupSenderHueSlot(senderKey) + 1)) % 360.0
}

/** Bubble colours for someone else's messages in a group. */
fun groupSenderBubbleTint(senderKey: String, themePrimary: Color, isDarkTheme: Boolean): VividBubbleTint =
    vividBubbleTint(groupSenderHue(senderKey, themePrimary), isDarkTheme)

/** Bubble colours for your own messages in a group: the theme's own hue, just as bright. */
fun ownGroupBubbleTint(themePrimary: Color, isDarkTheme: Boolean): VividBubbleTint =
    vividBubbleTint(Hct.fromInt(themePrimary.toArgb()).hue, isDarkTheme)

/**
 * Wupp's colours as seen from inside a bright bubble. Every part drawn in a bubble (text, times,
 * ticks, quotes, polls, voice notes, cards) reads these, so it stays readable on the new fill.
 * The bubble is always a light tone, so the parts take their light-mode look.
 */
fun WaColors.insideVividBubble(tint: VividBubbleTint): WaColors = copy(
    isDark = false,
    outgoingBubble = tint.container,
    incomingBubble = tint.container,
    textPrimary = tint.ink,
    textSecondary = tint.inkVariant,
    accentGreen = tint.accent,
    brightGreen = tint.accent,
    blueTick = tint.accent,
    quotedBg = tint.ink.copy(alpha = 0.08f),
    elevatedBar = tint.containerHigh,
    pillActiveBg = tint.containerHighest,
    pillActiveText = tint.ink,
    pillInactiveBg = tint.containerHigh,
    // Material's light-mode error and warning tones, which read on any light fill.
    antiDeleteRed = Color(0xFFBA1A1A),
    warningAmber = Color(0xFF8B5000),
    divider = tint.ink.copy(alpha = 0.14f)
)
