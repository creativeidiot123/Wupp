package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.max
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppExpressiveThemeTest {

    private fun contrast(a: Color, b: Color): Double {
        val hi = max(a.luminance(), b.luminance()).toDouble()
        val lo = min(a.luminance(), b.luminance()).toDouble()
        return (hi + 0.05) / (lo + 0.05)
    }

    private val presets = WuppThemeMode.entries.flatMap { mode ->
        listOf(false, true).map { pureBlack -> Triple(mode, pureBlack, wuppColorScheme(mode, pureBlackOled = pureBlack)) }
    }

    @Test
    fun surfaceLayersStepAwayFromTheBackgroundInOrder() {
        for ((mode, pureBlack, s) in presets) {
            val ladder = listOf(
                s.surfaceContainerLow,
                s.surfaceContainer,
                s.surfaceContainerHigh,
                s.surfaceContainerHighest
            ).map { contrast(it, s.surface) }
            for (i in 1 until ladder.size) {
                assertTrue("$mode pureBlack=$pureBlack layer $i not above the one below: $ladder", ladder[i] > ladder[i - 1])
            }
        }
    }

    @Test
    fun chatBubblesStandOutFromTheChatBackground() {
        for (mode in WuppThemeMode.entries) {
            for (pureBlack in listOf(false, true)) {
                val wa = colorsForTheme(mode, pureBlackOled = pureBlack)
                val incoming = contrast(wa.incomingBubble, wa.chatCanvas)
                val outgoing = contrast(wa.outgoingBubble, wa.chatCanvas)
                println("bubble contrast $mode pureBlack=$pureBlack in=%.2f out=%.2f".format(incoming, outgoing))
                assertTrue("$mode pureBlack=$pureBlack incoming $incoming", incoming >= 1.2)
                assertTrue("$mode pureBlack=$pureBlack outgoing $outgoing", outgoing >= 1.2)
            }
        }
    }

    @Test
    fun textOnTonalContainersAndOutlinesStayReadable() {
        for ((mode, pureBlack, s) in presets) {
            val label = "$mode pureBlack=$pureBlack"
            assertTrue("$label onSecondaryContainer", contrast(s.onSecondaryContainer, s.secondaryContainer) >= 4.5)
            assertTrue("$label onTertiaryContainer", contrast(s.onTertiaryContainer, s.tertiaryContainer) >= 4.5)
            assertTrue("$label onSurface on highest", contrast(s.onSurface, s.surfaceContainerHighest) >= 4.5)
            assertTrue("$label outline vs surface", contrast(s.outline, s.surface) >= 3.0)
        }
    }

    @Test
    fun pureBlackStartsTheLadderAtBlack() {
        val s = wuppColorScheme(WuppThemeMode.GLACIER, pureBlackOled = true)
        assertEquals(Color.Black, s.surface)
        assertEquals(Color.Black, s.surfaceContainerLowest)
    }

    @Test
    fun emphasizedStylesAreHeavierWithTheSameSize() {
        val t = WuppTypeScale.build(WuppTypeScale.Families.single(FontFamily.SansSerif), rtl = false)
        assertEquals(t.titleMedium.fontSize, t.titleMediumEmphasized.fontSize)
        assertEquals(t.bodyLarge.lineHeight, t.bodyLargeEmphasized.lineHeight)
        assertEquals(FontWeight.Medium, t.bodyLargeEmphasized.fontWeight)
        assertEquals(FontWeight.SemiBold, t.labelMediumEmphasized.fontWeight)
        assertEquals(FontWeight.Normal, t.titleLarge.fontWeight)
        assertEquals(FontWeight.Medium, t.titleLargeEmphasized.fontWeight)
        assertTrue(t.titleMediumEmphasized.fontWeight!!.weight > t.titleMedium.fontWeight!!.weight)
    }

    @Test
    fun rightToLeftDropsNegativeTracking() {
        val t = WuppTypeScale.build(WuppTypeScale.Families.single(FontFamily.SansSerif), rtl = true)
        assertTrue(t.displaySmall.letterSpacing.value >= 0f)
        assertTrue(t.titleLarge.letterSpacing.value >= 0f)
    }

    @Test
    fun newInstallsDefaultToFlexAndOldChoicesStay() {
        assertEquals(WuppFontStyle.FLEX, WuppFontStyle.fromStorageKey(null))
        assertEquals(WuppFontStyle.SYSTEM, WuppFontStyle.fromStorageKey(null, legacyUseSystemFont = true))
        assertEquals(WuppFontStyle.ROBO_CLEAN, WuppFontStyle.fromStorageKey("roboto"))
    }

    @Test
    fun oneTimeMigrationMovesOnlyTheOldDefaultFont() {
        val m = com.wa.beastclient.domain.stealth.StealthMatrixManager
        assertEquals("flex", m.fontStyleKeyAfterFlexMigration("roboto"))
        assertEquals("flex", m.fontStyleKeyAfterFlexMigration("Roboto"))
        assertEquals("system", m.fontStyleKeyAfterFlexMigration("system"))
        assertEquals("serif", m.fontStyleKeyAfterFlexMigration("serif"))
        assertEquals("custom", m.fontStyleKeyAfterFlexMigration("custom"))
        assertEquals(null, m.fontStyleKeyAfterFlexMigration(null))
    }
}
