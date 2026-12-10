package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import com.materialkolor.PaletteStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MaterialKolorThemeTest {

    @Test
    fun resolvePaletteStyleMatchesThemeCharacter() {
        assertEquals(PaletteStyle.Vibrant, resolvePaletteStyleForTheme(WuppThemeMode.NOIR_GOLD))
        assertEquals(PaletteStyle.TonalSpot, resolvePaletteStyleForTheme(WuppThemeMode.AMOLED))
        assertEquals(PaletteStyle.TonalSpot, resolvePaletteStyleForTheme(WuppThemeMode.LIGHT))
    }

    @Test
    fun generatedSchemesFillEveryRoleForLightAndDark() {
        val light = wuppColorScheme(WuppThemeMode.LIGHT)
        assertTrue(light.surface.luminanceOf() > 0.8f)
        assertNotEquals(Color.Unspecified, light.tertiaryContainer)
        assertNotEquals(Color.Unspecified, light.inversePrimary)

        val dark = wuppColorScheme(WuppThemeMode.NOIR_GOLD)
        assertTrue(dark.surface.luminanceOf() < 0.2f)
        assertNotEquals(dark.primaryContainer, dark.surface)
    }

    @Test
    fun amoledStartsAtBlack() {
        assertEquals(Color.Black, wuppColorScheme(WuppThemeMode.AMOLED).surface)
        assertNotEquals(Color.Black, wuppColorScheme(WuppThemeMode.NOIR_GOLD).surface)
    }

    @Test
    fun wuppColorsComeFromTheScheme() {
        val scheme = wuppColorScheme(WuppThemeMode.LIGHT)
        val wa = colorsForTheme(WuppThemeMode.LIGHT)
        assertFalse(wa.isDark)
        assertEquals(scheme.primary, wa.accentGreen)
        assertEquals(scheme.primaryContainer, wa.outgoingBubble)
        assertEquals(scheme.surfaceContainerHighest, wa.incomingBubble)
        assertEquals(scheme.surface, wa.appSurface)
        assertEquals(scheme.secondaryContainer, wa.pillActiveBg)

        val dark = colorsForTheme(WuppThemeMode.NOIR_GOLD)
        assertEquals(wuppColorScheme(WuppThemeMode.NOIR_GOLD).surfaceContainerHighest, dark.incomingBubble)

        val amoled = colorsForTheme(WuppThemeMode.AMOLED)
        assertEquals(wuppColorScheme(WuppThemeMode.AMOLED).surfaceContainerHigh, amoled.incomingBubble)
    }

    private fun Color.luminanceOf(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue
}
