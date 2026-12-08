package com.wa.beastclient.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupChatColorsTest {
    @Test
    fun senderColorsAreStableAndReserveTheThemeHueForOutgoing() {
        val primary = Color(0xFF006A60)
        val sender = "15550000100@s.whatsapp.net"
        val first = groupChatColors(sender, primary, darkTheme = false)
        val own = groupChatColors(null, primary, darkTheme = false)

        assertEquals(first, groupChatColors(sender, primary, darkTheme = false))
        assertEquals(first.avatar, groupChatColors(sender, primary, darkTheme = true).avatar)
        assertNotEquals(first.avatar, own.avatar)
        assertTrue((1..30).map { groupChatColors("member-$it", primary, false).avatar }.toSet().size >= 6)
    }

    @Test
    fun textAndAvatarsAreReadableAcrossThemesAndSenderColors() {
        val themePrimaries = listOf(0xFF006A60, 0xFFAA304E, 0xFF45619C, 0xFF806020, 0xFF7C4AAD)
        val backgrounds = listOf(Color(0xFFF9F2E6), Color(0xFF121218), Color(0xFF777777), Color.Black)
        val senders = listOf(null) + (1..16).map { "member-$it" }

        for (primary in themePrimaries) for (dark in listOf(false, true)) for (sender in senders) {
            val palette = groupChatColors(sender, Color(primary), dark)
            assertContrast(palette.body, palette.bubble, 7f)
            assertContrast(palette.detail, palette.bubble)
            assertContrast(palette.accent, palette.bubble)
            assertContrast(palette.onAvatar, palette.avatar)
            backgrounds.forEach { assertContrast(palette.labelOn(it), it) }
        }
    }

    private fun assertContrast(foreground: Color, background: Color, minimum: Float = 4.5f) {
        val light = foreground.luminance() + 0.05f
        val dark = background.luminance() + 0.05f
        val ratio = maxOf(light, dark) / minOf(light, dark)
        assertTrue("$foreground on $background was $ratio:1", ratio >= minimum)
    }
}
