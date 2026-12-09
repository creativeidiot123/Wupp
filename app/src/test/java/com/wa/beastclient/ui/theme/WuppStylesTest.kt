package com.wa.beastclient.ui.theme

import com.wa.beastclient.data.db.MessageEntity
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.components.ReceiptLevel
import com.wa.beastclient.ui.components.groupCallLogs
import com.wa.beastclient.ui.components.parseCallLog
import com.wa.beastclient.ui.components.receiptLevelOf
import com.wa.beastclient.ui.icons.WuppGlyphs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WuppStylesTest {

    @Test
    fun classicSettingsGlyphsAreUnique() {
        assertTrue(WuppGlyphs.names.size >= 77)
    }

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

    @Test
    fun receiptLevelsMapEveryStatus() {
        assertEquals(ReceiptLevel.READ, receiptLevelOf("played"))
        assertEquals(ReceiptLevel.DELIVERED, receiptLevelOf("DELIVERED"))
        assertEquals(ReceiptLevel.SENT, receiptLevelOf("LOCAL_SENT"))
        assertEquals(ReceiptLevel.PENDING, receiptLevelOf(""))
    }

    private fun call(id: String, jid: String, body: String, at: Long, fromMe: Boolean = false) = MessageEntity(
        id = id,
        chatJid = jid,
        senderJid = jid,
        isFromMe = fromMe,
        timestamp = at,
        body = body,
        msgType = "CALL"
    )

    @Test
    fun missedCallsCountOnlyWhenIncoming() {
        val incoming = parseCallLog(call("1", "a@s.whatsapp.net", "Missed voice call|No answer", 1_000L))
        val outgoing = parseCallLog(call("2", "a@s.whatsapp.net", "Voice call|No answer", 1_000L, fromMe = true))
        assertTrue(incoming.isMissed)
        assertFalse(outgoing.isMissed)
        assertTrue(parseCallLog(call("3", "a@s.whatsapp.net", "Video call|2 min", 1_000L)).isVideo)
    }

    @Test
    fun backToBackCallsWithOnePersonMerge() {
        val day = 1_750_000_000_000L
        val logs = listOf(
            call("1", "a@s.whatsapp.net", "Missed voice call|No answer", day + 3_000),
            call("2", "a@s.whatsapp.net", "Missed voice call|No answer", day + 2_000),
            call("3", "b@s.whatsapp.net", "Voice call|1 min", day + 1_000),
            call("4", "a@s.whatsapp.net", "Missed voice call|No answer", day)
        )
        val groups = groupCallLogs(logs)
        assertEquals(listOf(2, 1, 1), groups.map { it.count })
        assertEquals("1", groups.first().head.id)
        assertNotEquals(groups[0].head.chatJid, groups[1].head.chatJid)
    }

    @Test
    fun callsOnDifferentDaysStaySeparate() {
        val day = 1_750_000_000_000L
        val logs = listOf(
            call("1", "a@s.whatsapp.net", "Voice call|1 min", day + 2 * 86_400_000L),
            call("2", "a@s.whatsapp.net", "Voice call|1 min", day)
        )
        assertEquals(2, groupCallLogs(logs).size)
    }
}
