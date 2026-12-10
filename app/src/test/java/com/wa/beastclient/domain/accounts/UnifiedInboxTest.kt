package com.wa.beastclient.domain.accounts

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnifiedInboxTest {

    @Test
    fun `slot is read from the process name`() {
        val pkg = "com.wupp.app"
        assertEquals(0, ProcessSlot.slotFromProcessName(pkg, pkg))
        assertEquals(0, ProcessSlot.slotFromProcessName(null, pkg))
        assertEquals(1, ProcessSlot.slotFromProcessName("$pkg:acct1", pkg))
        assertEquals(3, ProcessSlot.slotFromProcessName("$pkg:acct3", pkg))
        // Out of range or other processes (Room, WebView...) are never treated as a slot.
        assertEquals(0, ProcessSlot.slotFromProcessName("$pkg:acct4", pkg))
        assertEquals(0, ProcessSlot.slotFromProcessName("$pkg:acct0", pkg))
        assertEquals(0, ProcessSlot.slotFromProcessName("$pkg:remote", pkg))
    }

    @Test
    fun `notification keys only change for extra-account processes`() {
        assertEquals("123@s.whatsapp.net", ProcessSlot.notificationKey("123@s.whatsapp.net", slot = 0))
        assertEquals("slot2|123@s.whatsapp.net", ProcessSlot.notificationKey("123@s.whatsapp.net", slot = 2))
    }

    @Test
    fun `tagged chat ids round trip and keep the server suffix`() {
        val tagged = UnifiedJid.encode("acc_2", "12345@g.us")
        assertTrue(UnifiedJid.isForeign(tagged))
        assertTrue(tagged.endsWith("@g.us"))
        assertEquals("acc_2" to "12345@g.us", UnifiedJid.decode(tagged))
        assertEquals("acc_2", UnifiedJid.accountOf(tagged))
        assertEquals("12345@g.us", UnifiedJid.realJid(tagged))
    }

    @Test
    fun `plain chat ids are left alone`() {
        assertFalse(UnifiedJid.isForeign("12345@s.whatsapp.net"))
        assertNull(UnifiedJid.decode("12345@s.whatsapp.net"))
        assertEquals("12345@s.whatsapp.net", UnifiedJid.realJid("12345@s.whatsapp.net"))
        assertNull(UnifiedJid.decode("acct~broken"))
    }

    @Test
    fun `overlay reads shared values and keeps its own writes private`() {
        val base = MapPrefs(mutableMapOf("theme" to "dark", "font" to 14))
        val overlay = MapPrefs()
        val prefs = SlotSharedPreferences(base, overlay)

        assertEquals("dark", prefs.getString("theme", null))
        prefs.edit().putString("theme", "light").putInt("size", 3).commit()

        assertEquals("light", prefs.getString("theme", null))
        assertEquals(3, prefs.getInt("size", 0))
        // The shared file the main process owns is never written.
        assertEquals("dark", base.getString("theme", null))
        assertFalse(base.contains("size"))
    }

    @Test
    fun `overlay remembers removed keys without touching the shared file`() {
        val base = MapPrefs(mutableMapOf("draft" to "hi"))
        val prefs = SlotSharedPreferences(base, MapPrefs())

        prefs.edit().remove("draft").commit()
        assertFalse(prefs.contains("draft"))
        assertNull(prefs.getString("draft", null))
        assertTrue(base.contains("draft"))
        assertFalse(prefs.all.containsKey("draft"))

        prefs.edit().putString("draft", "again").commit()
        assertEquals("again", prefs.getString("draft", null))
    }

    @Test
    fun `overlay clear hides every shared key`() {
        val base = MapPrefs(mutableMapOf("a" to 1, "b" to true))
        val prefs = SlotSharedPreferences(base, MapPrefs())
        prefs.edit().clear().commit()
        assertTrue(prefs.all.isEmpty())
        assertEquals(2, base.all.size)
    }

    @Test
    fun `unified inbox badges resolve equally for primary and extra accounts`() {
        val primary = com.wa.beastclient.ui.components.UnifiedAccountBadge(
            accountId = "default",
            label = "Personal",
            color = androidx.compose.ui.graphics.Color(0xFF1E88E5)
        )
        val work = com.wa.beastclient.ui.components.UnifiedAccountBadge(
            accountId = "acc_2",
            label = "Work",
            color = androidx.compose.ui.graphics.Color(0xFFE53935)
        )
        val singleUi = com.wa.beastclient.ui.components.UnifiedInboxUi(
            badges = mapOf("default" to primary),
            thisAccountId = "default"
        )
        assertFalse(singleUi.active)
        assertNull(singleUi.badgeFor("12345@s.whatsapp.net"))

        val mergedUi = com.wa.beastclient.ui.components.UnifiedInboxUi(
            badges = linkedMapOf("default" to primary, "acc_2" to work),
            thisAccountId = "default"
        )
        assertTrue(mergedUi.active)
        assertEquals(primary, mergedUi.badgeFor("12345@s.whatsapp.net"))
        assertEquals(work, mergedUi.badgeFor(UnifiedJid.encode("acc_2", "12345@s.whatsapp.net")))
    }

    @Test
    fun `accountInboxColorOrNull supports no-color sentinel, custom color, and automatic fallback`() {
        val noColor = WuppAccount(id = "default", label = "Personal", color = ACCOUNT_COLOR_NONE)
        assertNull(com.wa.beastclient.ui.components.accountInboxColorOrNull(noColor, listIndex = 0))

        val autoColor = WuppAccount(id = "acc_2", label = "Work", color = null)
        assertEquals(
            com.wa.beastclient.ui.components.accountBadgeColor(1),
            com.wa.beastclient.ui.components.accountInboxColorOrNull(autoColor, listIndex = 1)
        )

        val customArgb = 0xFF8E24AA.toInt()
        val customColor = WuppAccount(id = "acc_3", label = "Alt", color = customArgb)
        assertEquals(
            androidx.compose.ui.graphics.Color(customArgb),
            com.wa.beastclient.ui.components.accountInboxColorOrNull(customColor, listIndex = 2)
        )
    }

    /** Minimal in-memory SharedPreferences for plain JVM tests. */
    private class MapPrefs(private val map: MutableMap<String, Any?> = mutableMapOf()) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = HashMap(map)
        override fun getString(key: String?, defValue: String?) = map[key] as? String ?: defValue
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(key: String?, defValues: MutableSet<String>?) =
            (map[key] as? Set<String>)?.toMutableSet() ?: defValues
        override fun getInt(key: String?, defValue: Int) = map[key] as? Int ?: defValue
        override fun getLong(key: String?, defValue: Long) = map[key] as? Long ?: defValue
        override fun getFloat(key: String?, defValue: Float) = map[key] as? Float ?: defValue
        override fun getBoolean(key: String?, defValue: Boolean) = map[key] as? Boolean ?: defValue
        override fun contains(key: String?) = map.containsKey(key)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            private val ops = mutableListOf<(MutableMap<String, Any?>) -> Unit>()
            private fun op(f: (MutableMap<String, Any?>) -> Unit) = apply { ops += f }
            override fun putString(k: String?, v: String?) = op { it[k!!] = v }
            override fun putStringSet(k: String?, v: MutableSet<String>?) = op { it[k!!] = v?.toSet() }
            override fun putInt(k: String?, v: Int) = op { it[k!!] = v }
            override fun putLong(k: String?, v: Long) = op { it[k!!] = v }
            override fun putFloat(k: String?, v: Float) = op { it[k!!] = v }
            override fun putBoolean(k: String?, v: Boolean) = op { it[k!!] = v }
            override fun remove(k: String?) = op { it.remove(k) }
            override fun clear() = op { it.clear() }
            override fun commit(): Boolean {
                ops.forEach { it(map) }
                return true
            }
            override fun apply() {
                commit()
            }
        }
    }
}
