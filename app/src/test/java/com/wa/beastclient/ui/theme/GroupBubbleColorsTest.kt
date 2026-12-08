package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.materialkolor.hct.Hct
import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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

    private val primaries = listOf(
        Color(0xFF006A60), // teal
        Color(0xFF8B4A62), // pink
        Color(0xFF7A5900), // gold
        Color(0xFF3F5F90), // blue
        Color(0xFF8F4C38)  // orange
    )

    @Test
    fun textIsReadableOnEveryBubbleInLightAndDark() {
        for (primary in primaries) for (dark in listOf(false, true)) {
            val tints = (0 until 40).map { groupSenderBubbleTint("member$it@s.whatsapp.net", primary, dark) } +
                ownGroupBubbleTint(primary, dark)
            for (t in tints) {
                assertTrue("ink on ${t.container}", contrast(t.ink, t.container) >= 7.0)
                assertTrue("quiet text on ${t.container}", contrast(t.inkVariant, t.container) >= 4.5)
                assertTrue("accent on ${t.container}", contrast(t.accent, t.container) >= 4.5)
            }
        }
    }

    @Test
    fun senderLabelsAreReadableOnTheChatCanvas() {
        val canvases = listOf(Color(0xFFF9F2E6), Color(0xFF121218), Color(0xFF777777), Color.Black)
        for (primary in primaries) for (dark in listOf(false, true)) for (i in 0 until 16) {
            val tint = groupSenderBubbleTint("member$i@s.whatsapp.net", primary, dark)
            for (canvas in canvases) assertTrue(contrast(tint.labelOn(canvas), canvas) >= 4.5)
        }
    }

    @Test
    fun bubblesStayLightSoDarkInkWorksInDarkMode() {
        for (primary in primaries) {
            assertTrue(ownGroupBubbleTint(primary, isDarkTheme = true).container.luminance() > 0.4f)
            assertTrue(groupSenderBubbleTint("a@lid", primary, isDarkTheme = true).container.luminance() > 0.4f)
        }
    }

    @Test
    fun samePersonAlwaysGetsTheSameColour() {
        val primary = primaries.first()
        val a = groupSenderBubbleTint("123@s.whatsapp.net", primary, isDarkTheme = false)
        val b = groupSenderBubbleTint("123@s.whatsapp.net", primary, isDarkTheme = false)
        assertEquals(a, b)
    }

    @Test
    fun otherPeopleNeverShareYourHue() {
        for (primary in primaries) {
            val ownHue = Hct.fromInt(primary.toArgb()).hue
            for (i in 0 until 60) {
                val hue = groupSenderHue("p$i@lid", primary)
                assertTrue(hueGap(hue, ownHue) >= 39.0)
            }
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
        val tint = ownGroupBubbleTint(primaries.first(), isDarkTheme = true)
        val inside = WaAmoledColors.insideVividBubble(tint)
        assertFalse(inside.isDark)
        assertEquals(tint.container, inside.outgoingBubble)
        assertEquals(tint.ink, inside.textPrimary)
        assertNotEquals(WaAmoledColors.textPrimary, inside.textPrimary)
    }
}
