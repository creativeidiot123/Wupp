package com.wa.beastclient.domain.settings

import com.wa.beastclient.domain.stealth.StealthMatrixManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
class AppearanceBackupRestoreTest {
    @Test
    fun legacyAppearanceSettingsAreIgnoredOnRestore() {
        val settings = mapOf(
            "app_theme_mode" to "light",
            "app_accent_color" to "ocean",
            "dynamic_material_you" to false,
            "icon_pack" to "pixel",
            "tick_style" to "classic",
            "bubble_style" to "classic",
            "font_style" to "custom",
            "use_system_font" to true
        )
        assertEquals(0, StealthMatrixManager.importPortableSettings(settings))
        assertTrue(StealthMatrixManager.exportPortableSettings().keys.none { it in settings })
    }
}
