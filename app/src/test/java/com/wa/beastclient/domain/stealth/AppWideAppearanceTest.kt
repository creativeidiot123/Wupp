package com.wa.beastclient.domain.stealth

import com.wa.beastclient.ui.theme.WuppAccentColor
import com.wa.beastclient.ui.theme.WuppThemeMode
import org.junit.Assert.assertEquals
import org.junit.Test

class AppWideAppearanceTest {

    @Test
    fun takesTheSharedLookButKeepsTheAccountsOwnSettings() {
        val account = GlobalStealthConfig(
            themeMode = WuppThemeMode.AMOLED,
            accentColor = WuppAccentColor.DEFAULT,
            dynamicMaterialYou = false,
            hideReadReceipts = true,
            enterIsSend = true
        )
        val shared = GlobalStealthConfig(
            themeMode = WuppThemeMode.entries.first { it != WuppThemeMode.AMOLED },
            accentColor = WuppAccentColor.PINK,
            dynamicMaterialYou = true,
            pureBlackOled = true,
            customOutgoingBubbleArgb = 0xFF123456L,
            tapHaptics = false,
            hideReadReceipts = false,
            enterIsSend = false
        )

        val merged = with(StealthMatrixManager) { account.withAppearanceOf(shared) }

        assertEquals(shared.themeMode, merged.themeMode)
        assertEquals(WuppAccentColor.PINK, merged.accentColor)
        assertEquals(true, merged.dynamicMaterialYou)
        assertEquals(true, merged.pureBlackOled)
        assertEquals(0xFF123456L, merged.customOutgoingBubbleArgb)
        assertEquals(false, merged.tapHaptics)
        // Privacy and chat settings stay per account.
        assertEquals(true, merged.hideReadReceipts)
        assertEquals(true, merged.enterIsSend)
    }
}
