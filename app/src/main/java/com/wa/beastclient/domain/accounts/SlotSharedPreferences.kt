package com.wa.beastclient.domain.accounts

import android.content.SharedPreferences

/**
 * App-wide settings as seen from an extra-account process.
 *
 * SharedPreferences keeps a full copy of each file per process and writes the whole copy back on
 * every change. If two processes wrote the same app-wide file, each would silently undo the
 * other's changes. So an extra-account process reads the shared file but writes its changes to
 * its own overlay file, and reads its own changes back from there first.
 *
 * Removed keys are remembered in the overlay too, so a key deleted here stays deleted here even
 * though the shared file still has it.
 */
internal class SlotSharedPreferences(
    private val base: SharedPreferences,
    private val overlay: SharedPreferences
) : SharedPreferences {

    private fun removedKeys(): Set<String> = overlay.getStringSet(REMOVED_KEYS, emptySet()) ?: emptySet()

    private fun source(key: String?): SharedPreferences? {
        if (key == null) return base
        if (overlay.contains(key)) return overlay
        if (key in removedKeys()) return null
        return base
    }

    override fun getAll(): MutableMap<String, *> {
        val removed = removedKeys()
        val merged = HashMap<String, Any?>()
        base.all.forEach { (k, v) -> if (k !in removed) merged[k] = v }
        overlay.all.forEach { (k, v) -> if (k != REMOVED_KEYS) merged[k] = v }
        return merged
    }

    override fun getString(key: String?, defValue: String?): String? =
        source(key)?.getString(key, defValue) ?: defValue

    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        source(key)?.getStringSet(key, defValues) ?: defValues

    override fun getInt(key: String?, defValue: Int): Int = source(key)?.getInt(key, defValue) ?: defValue

    override fun getLong(key: String?, defValue: Long): Long = source(key)?.getLong(key, defValue) ?: defValue

    override fun getFloat(key: String?, defValue: Float): Float = source(key)?.getFloat(key, defValue) ?: defValue

    override fun getBoolean(key: String?, defValue: Boolean): Boolean =
        source(key)?.getBoolean(key, defValue) ?: defValue

    override fun contains(key: String?): Boolean = when {
        key == null -> false
        overlay.contains(key) -> true
        key in removedKeys() -> false
        else -> base.contains(key)
    }

    override fun edit(): SharedPreferences.Editor = OverlayEditor()

    private val listeners = java.util.concurrent.ConcurrentHashMap<
        SharedPreferences.OnSharedPreferenceChangeListener,
        SharedPreferences.OnSharedPreferenceChangeListener
        >()

    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        val forward = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key != REMOVED_KEYS) listener.onSharedPreferenceChanged(this, key)
        }
        listeners[listener] = forward
        overlay.registerOnSharedPreferenceChangeListener(forward)
    }

    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        listeners.remove(listener)?.let { overlay.unregisterOnSharedPreferenceChangeListener(it) }
    }

    private inner class OverlayEditor : SharedPreferences.Editor {
        private val puts = LinkedHashMap<String, Any?>()
        private val removes = LinkedHashSet<String>()
        private var clearAll = false

        private fun put(key: String?, value: Any?): SharedPreferences.Editor {
            if (key != null && key != REMOVED_KEYS) {
                removes.remove(key)
                puts[key] = value
            }
            return this
        }

        override fun putString(key: String?, value: String?) = put(key, value)
        override fun putStringSet(key: String?, values: MutableSet<String>?) = put(key, values?.toSet())
        override fun putInt(key: String?, value: Int) = put(key, value)
        override fun putLong(key: String?, value: Long) = put(key, value)
        override fun putFloat(key: String?, value: Float) = put(key, value)
        override fun putBoolean(key: String?, value: Boolean) = put(key, value)

        override fun remove(key: String?): SharedPreferences.Editor {
            if (key != null && key != REMOVED_KEYS) {
                puts.remove(key)
                removes.add(key)
            }
            return this
        }

        override fun clear(): SharedPreferences.Editor {
            clearAll = true
            puts.clear()
            removes.clear()
            return this
        }

        private fun build(): SharedPreferences.Editor {
            val ed = overlay.edit()
            val removed = if (clearAll) {
                ed.clear()
                base.all.keys.toMutableSet()
            } else {
                removedKeys().toMutableSet()
            }
            for (key in removes) {
                ed.remove(key)
                removed.add(key)
            }
            for ((key, value) in puts) {
                removed.remove(key)
                @Suppress("UNCHECKED_CAST")
                when (value) {
                    null -> {
                        ed.remove(key)
                        removed.add(key)
                    }
                    is String -> ed.putString(key, value)
                    is Set<*> -> ed.putStringSet(key, value as Set<String>)
                    is Int -> ed.putInt(key, value)
                    is Long -> ed.putLong(key, value)
                    is Float -> ed.putFloat(key, value)
                    is Boolean -> ed.putBoolean(key, value)
                }
            }
            ed.putStringSet(REMOVED_KEYS, removed)
            return ed
        }

        override fun commit(): Boolean = build().commit()
        override fun apply() = build().apply()
    }

    companion object {
        private const val REMOVED_KEYS = "__wupp_slot_removed_keys__"

        fun overlayName(baseName: String, slot: Int): String = "${baseName}__slot$slot"
    }
}
