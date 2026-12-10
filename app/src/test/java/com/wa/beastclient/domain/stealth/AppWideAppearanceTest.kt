package com.wa.beastclient.domain.stealth

import org.junit.Assert.assertEquals
import org.junit.Test

class AppWideAppearanceTest {

    @Test
    fun takesTheSharedLookButKeepsTheAccountsOwnSettings() {
        val account = GlobalStealthConfig(
            hideReadReceipts = true,
            enterIsSend = true
        )
        val shared = GlobalStealthConfig(
            classicFlatLook = true,
            tapHaptics = false,
            hideReadReceipts = false,
            enterIsSend = false
        )

        val merged = with(StealthMatrixManager) { account.withAppearanceOf(shared) }

        assertEquals(true, merged.classicFlatLook)
        assertEquals(false, merged.tapHaptics)
        // Privacy and chat settings stay per account.
        assertEquals(true, merged.hideReadReceipts)
        assertEquals(true, merged.enterIsSend)
    }
}
