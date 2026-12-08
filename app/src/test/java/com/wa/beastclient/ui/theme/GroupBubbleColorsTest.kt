package com.wa.beastclient.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import com.materialkolor.hct.Hct
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class GroupBubbleColorsTest {

    private fun contrast(a: Color, b: Color): Double {
        val la = a.luminance() + 0.05
        val lb = b.luminance() + 0.05
        return (max(la, lb) / min(la, lb)).toDouble()
    }

    private fun hueGap(a: Double, b: Double): Double {
        val d = abs(a - b) % 360.0
        return min(d, 360.0 - d)
    }

    private fun chroma(c: Color) = Hct.fromInt(c.toArgb()).chroma

    /** Every built-in theme, with the scheme, dark flag and palette style the app really uses. */
    private data class Theme(val mode: WuppThemeMode, val scheme: ColorScheme, val dark: Boolean)

    private val themes = WuppThemeMode.entries.map { mode ->
        Theme(mode, wuppColorScheme(mode), presetFor(mode).isDark)
    }

    private fun Theme.sender(key: String) =
        groupSenderBubbleTint(key, scheme.primary, dark)

    private val keys = (0 until 30).map { "member$it@s.whatsapp.net" }

    @Test
    fun textAndTicksReadOnEveryBubble() {
        for (t in themes) {
            for (tint in keys.map { t.sender(it) } + t.scheme.groupBubbleTint()) {
                assertTrue("${t.mode} ink", contrast(tint.ink, tint.container) >= 4.5)
                assertTrue("${t.mode} times", contrast(tint.inkVariant, tint.container) >= 4.5)
                // Read ticks and links are the scheme's primary; ticks are icons, so 3:1 is the bar.
                assertTrue("${t.mode} read ticks", contrast(tint.accent, tint.container) >= 3.0)
            }
        }
    }

    @Test
    fun senderNamesReadOnTheChatBackground() {
        for (t in themes) for (key in keys) {
            assertTrue("${t.mode} $key", contrast(t.sender(key).label, t.scheme.surface) >= 4.5)
        }
    }

    @Test
    fun senderBubblesAreAsColourfulAsYourOwn() {
        // Made with the theme's own rules, so no one's bubble is neon next to a soft theme.
        // (Some hues can't get as colourful as others, so only "much louder" is a failure.)
        for (t in themes) {
            val own = chroma(t.scheme.groupBubbleTint().container)
            for (key in keys) {
                val sender = chroma(t.sender(key).container)
                assertTrue("${t.mode}: own $own vs sender $sender", sender <= own + 20.0)
            }
        }
    }

    @Test
    fun samePersonAlwaysGetsTheSameColours() {
        val t = themes.first()
        assertSame(t.sender("123@s.whatsapp.net"), t.sender("123@s.whatsapp.net"))
    }

    @Test
    fun otherPeopleStayInYourThemesColourFamily() {
        // Near neighbours of the theme's hue, like Material's harmonized colours: never your exact
        // hue, never the far side of the wheel (no green people in a pink theme).
        for (t in themes) {
            val ownHue = Hct.fromInt(t.scheme.primary.toArgb()).hue
            for (key in keys) {
                val gap = hueGap(groupSenderHue(key, t.scheme.primary), ownHue)
                assertTrue("${t.mode} $key gap $gap", gap in 20.0..80.0)
            }
        }
    }

    @Test
    fun senderBubblesStaySoftOnVibrantThemes() {
        // Vibrant themes make your own bubbles loud; everyone else's stay Material's calm tonal
        // containers: light in light mode, deep in dark mode.
        for (t in themes) for (key in keys) {
            val tone = Hct.fromInt(t.sender(key).container.toArgb()).tone
            if (t.dark) assertTrue("${t.mode} tone $tone", tone <= 40.0)
            else assertTrue("${t.mode} tone $tone", tone >= 70.0)
        }
    }

    @Test
    fun membersSpreadAcrossSeveralColours() {
        val slots = (0 until 50).map { groupSenderHueSlot("+91 98$it@s.whatsapp.net") }.toSet()
        assertTrue(slots.size >= 5)
        assertFalse(slots.any { it !in 0 until GROUP_SENDER_HUE_SLOTS })
    }

    @Test
    fun insideBubbleColoursFollowTheTint() {
        val t = themes.first { it.dark }
        val tint = t.scheme.groupBubbleTint()
        val inside = WaAmoledColors.insideVividBubble(tint)
        assertTrue(inside.isDark)
        assertEquals(tint.container, inside.outgoingBubble)
        assertEquals(tint.ink, inside.textPrimary)
        assertEquals(tint.accent, inside.blueTick)
    }

    @Test
    fun partsInsideFollowTheBubbleNotTheAppMode() {
        // Vibrant dark themes have mid-tone containers with dark text; times, ticks and the
        // voice-note waveform must then stay dark too instead of switching to white.
        for (t in themes) for (tint in keys.map { t.sender(it) } + t.scheme.groupBubbleTint()) {
            val lightInk = tint.ink.luminance() > tint.container.luminance()
            assertEquals("${t.mode}", lightInk, tint.isDark)
            assertEquals(lightInk, WaAmoledColors.insideVividBubble(tint).isDark)
        }
    }

    @Test
    fun yourBubblesInGroupsMatchYourOneToOneBubbles() {
        // Dynamic roles, not fixed ones: your group bubbles are the same primaryContainer as everywhere else.
        for (t in themes) {
            val own = t.scheme.groupBubbleTint()
            assertEquals(t.scheme.primaryContainer, own.container)
            assertEquals(t.scheme.onPrimaryContainer, own.ink)
        }
    }
}
