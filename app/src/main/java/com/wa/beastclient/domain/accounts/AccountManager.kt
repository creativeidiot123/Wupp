package com.wa.beastclient.domain.accounts

import com.wa.beastclient.R

import com.wa.beastclient.core.i18n.appString

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class WuppAccount(
    val id: String,
    val label: String,
    val ownJid: String = "",
    val pushName: String = "",
    val createdAtMs: Long = System.currentTimeMillis(),
    val lastActiveAtMs: Long = System.currentTimeMillis(),
    /**
     * Color (ARGB) that marks this account's chats in the unified inbox, picked in the account
     * sheet. Null means the automatic color from the account's place in the list.
     */
    val color: Int? = null
) {
    val displayPhone: String
        get() {
            val user = ownJid.trim().substringBefore("@").substringBefore(":")
            return if (user.isNotBlank() && user.all { it.isDigit() }) "+$user" else ""
        }

    val displayTitle: String
        get() = label.ifBlank {
            pushName.ifBlank { displayPhone.ifBlank { appString(R.string.settings_category_account_label) } }
        }
}

/**
 * Manages isolated single-active-account storage roots (`filesDir/accounts/<id>/` and per-account
 * Room DB / SharedPreferences) while preserving `DEFAULT_ACCOUNT_ID` on legacy root paths so
 * existing single-account installs keep all chats and linked sessions without migration risk.
 */
object AccountManager {
    const val DEFAULT_ACCOUNT_ID = "default"
    private const val REGISTRY_PREFS = "wupp_accounts_registry"
    private const val KEY_ACCOUNTS_JSON = "accounts_json"
    private const val KEY_ACTIVE_ACCOUNT_ID = "active_account_id"

    private val ACCOUNT_PREF_BASES = listOf(
        "wupp_stealth_matrix",
        "wupp_sticker_favorites",
        "wupp_migrations",
        "wupp_gallery_exported",
        "wupp_jid_aliases",
        "wupp_group_locks",
        "wupp_settings_backup_pending",
        "wupp_chat_pin_sync"
    )

    private val _accounts = MutableStateFlow(listOf(defaultAccount()))
    val accounts: StateFlow<List<WuppAccount>> = _accounts.asStateFlow()

    private val _activeAccountId = MutableStateFlow(DEFAULT_ACCOUNT_ID)
    val activeAccountId: StateFlow<String> = _activeAccountId.asStateFlow()

    private val _accountGeneration = MutableStateFlow(0L)
    val accountGeneration: StateFlow<Long> = _accountGeneration.asStateFlow()

    @Volatile
    private var initialized = false

    /**
     * True in an extra-account process that has no account assigned (the main process took the
     * account back while this process was starting). Such a process must not connect anything.
     */
    @Volatile
    var slotOrphaned: Boolean = false
        private set

    /**
     * Names of the SharedPreferences files that belong to one account. In an extra-account
     * process these are written for real; every other file is shared app-wide and only gets a
     * private overlay there (see SlotSharedPreferences), so two processes never overwrite each
     * other's settings.
     */
    private val scopedPrefNames = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun isAccountScopedPrefsName(name: String): Boolean {
        if (name in scopedPrefNames) return true
        val active = _activeAccountId.value
        return active != DEFAULT_ACCOUNT_ID && name.endsWith("__acct_$active")
    }

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val prefs = registryPrefs(context)
            val loaded = decodeAccountsJson(prefs.getString(KEY_ACCOUNTS_JSON, null))
            val ensured = if (loaded.isEmpty()) listOf(defaultAccount()) else loaded
            if (ProcessSlot.isSlot) {
                // An extra-account process serves exactly the account the main process gave its
                // slot. It never writes the shared account registry.
                val assigned = AccountSlots.accountForSlot(context, ProcessSlot.index)
                    ?.takeIf { id -> ensured.any { it.id == id } && AccountSlots.canHost(context, id) }
                slotOrphaned = assigned == null
                _accounts.value = ensured
                _activeAccountId.value = assigned ?: ensured.first().id
                initialized = true
                return
            }
            val storedActive = sanitizeAccountId(prefs.getString(KEY_ACTIVE_ACCOUNT_ID, null).orEmpty())
            val resolvedActive = if (ensured.any { it.id == storedActive }) storedActive else ensured.first().id
            _accounts.value = ensured
            _activeAccountId.value = resolvedActive
            persistLocked(prefs, ensured, resolvedActive)
            initialized = true
        }
    }

    fun getActiveAccount(): WuppAccount {
        val curId = _activeAccountId.value
        return _accounts.value.firstOrNull { it.id == curId } ?: _accounts.value.first()
    }

    fun dataDir(context: Context, accountId: String = _activeAccountId.value): File {
        val cleanId = sanitizeAccountId(accountId)
        val root = context.applicationContext.filesDir
        return if (cleanId == DEFAULT_ACCOUNT_ID) {
            root
        } else {
            File(root, "accounts/$cleanId").apply { if (!exists()) mkdirs() }
        }
    }

    fun roomDatabaseFile(context: Context, accountId: String = _activeAccountId.value): File {
        val cleanId = sanitizeAccountId(accountId)
        val baseDir = dataDir(context, cleanId)
        return File(baseDir, "wa_ui.db")
    }

    fun prefsName(baseName: String, accountId: String = _activeAccountId.value): String =
        scopedPrefsName(baseName, accountId)

    fun getScopedPreferences(
        context: Context,
        baseName: String,
        accountId: String = _activeAccountId.value
    ): SharedPreferences {
        val name = scopedPrefsName(baseName, accountId)
        scopedPrefNames.add(name)
        return context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)
    }

    /**
     * Re-reads [accountId]'s own settings files that this process has open. Android caches a
     * settings file per process, so after an extra-account process wrote them (unified inbox),
     * the main process must reload before it uses that account again, or it would write back
     * its older copy.
     */
    @Suppress("DEPRECATION")
    fun reloadScopedPreferences(context: Context, accountId: String) {
        val cleanId = sanitizeAccountId(accountId)
        val suffix = "__acct_$cleanId"
        scopedPrefNames
            .filter { if (cleanId == DEFAULT_ACCOUNT_ID) !it.contains("__acct_") else it.endsWith(suffix) }
            .forEach { name ->
                // MODE_MULTI_PROCESS makes Android reload the file if another process changed it.
                runCatching { context.applicationContext.getSharedPreferences(name, Context.MODE_MULTI_PROCESS) }
            }
    }

    fun createAccount(context: Context, label: String = ""): WuppAccount {
        init(context)
        check(ProcessSlot.isMain) { "Accounts are managed from the main process" }
        synchronized(this) {
            val existing = _accounts.value.toMutableList()
            val nextNum = existing.size + 1
            var candidateId = "acc_${nextNum}"
            var bump = nextNum
            while (existing.any { it.id == candidateId }) {
                bump += 1
                candidateId = "acc_$bump"
            }
            val now = System.currentTimeMillis()
            val cleanLabel = label.trim().ifBlank { appString(R.string.account_account, nextNum) }
            val created = WuppAccount(
                id = candidateId,
                label = cleanLabel,
                createdAtMs = now,
                lastActiveAtMs = now
            )
            dataDir(context, created.id)
            existing += created
            _accounts.value = existing
            persistLocked(registryPrefs(context), existing, _activeAccountId.value)
            return created
        }
    }

    fun renameAccount(context: Context, accountId: String, newLabel: String) {
        init(context)
        val cleanLabel = newLabel.trim()
        if (cleanLabel.isBlank() || ProcessSlot.isSlot) return
        synchronized(this) {
            val updated = _accounts.value.map { acc ->
                if (acc.id == accountId) acc.copy(label = cleanLabel) else acc
            }
            _accounts.value = updated
            persistLocked(registryPrefs(context), updated, _activeAccountId.value)
        }
    }

    /** Sets the unified inbox color of [accountId]; null goes back to the automatic one. */
    fun setAccountColor(context: Context, accountId: String, color: Int?) {
        init(context)
        if (ProcessSlot.isSlot) return
        synchronized(this) {
            val updated = _accounts.value.map { acc ->
                if (acc.id == accountId) acc.copy(color = color) else acc
            }
            if (updated == _accounts.value) return
            _accounts.value = updated
            persistLocked(registryPrefs(context), updated, _activeAccountId.value)
        }
    }

    fun updateActiveIdentity(context: Context, ownJid: String, pushName: String? = null) {
        init(context)
        val cleanJid = ownJid.trim()
        val cleanPush = pushName?.trim().orEmpty()
        if (cleanJid.isBlank() && cleanPush.isBlank()) return
        if (cleanJid.isNotBlank() && ProcessSlot.isMain) {
            // Linked again in the main process: the slot may host it again.
            AccountSlots.clearLoggedOut(context, _activeAccountId.value)
        }
        synchronized(this) {
            val targetId = _activeAccountId.value
            var changed = false
            val updated = _accounts.value.map { acc ->
                if (acc.id != targetId) {
                    acc
                } else {
                    val nextJid = cleanJid.ifBlank { acc.ownJid }
                    val nextPush = cleanPush.ifBlank { acc.pushName }
                    if (nextJid != acc.ownJid || nextPush != acc.pushName) {
                        changed = true
                        acc.copy(ownJid = nextJid, pushName = nextPush)
                    } else {
                        acc
                    }
                }
            }
            if (changed) {
                _accounts.value = updated
                persistLocked(registryPrefs(context), updated, targetId)
            }
        }
    }

    fun clearActiveIdentity(context: Context) {
        init(context)
        // Chat settings waiting from a restored backup belong to the account that just logged out.
        runCatching {
            com.wa.beastclient.domain.settings.SettingsBackupPending.clear(context, _activeAccountId.value)
        }
        if (ProcessSlot.isSlot) {
            // Tell the main process this account needs linking again, so it stops keeping a
            // process running for it.
            AccountSlots.markLoggedOut(context, _activeAccountId.value)
        }
        synchronized(this) {
            val targetId = _activeAccountId.value
            var changed = false
            val updated = _accounts.value.map { acc ->
                if (acc.id == targetId && (acc.ownJid.isNotBlank() || acc.pushName.isNotBlank())) {
                    changed = true
                    acc.copy(ownJid = "", pushName = "")
                } else {
                    acc
                }
            }
            if (changed) {
                _accounts.value = updated
                persistLocked(registryPrefs(context), updated, targetId)
            }
        }
    }

    fun setActiveAccount(context: Context, targetAccountId: String): Boolean {
        init(context)
        // An extra-account process is tied to its one account for its whole life.
        if (ProcessSlot.isSlot) return false
        val cleanTarget = sanitizeAccountId(targetAccountId)
        synchronized(this) {
            val current = _accounts.value
            if (current.none { it.id == cleanTarget }) return false
            val now = System.currentTimeMillis()
            val updated = current.map { acc ->
                if (acc.id == cleanTarget) acc.copy(lastActiveAtMs = now) else acc
            }
            _accounts.value = updated
            _activeAccountId.value = cleanTarget
            persistLocked(registryPrefs(context), updated, cleanTarget)
            _accountGeneration.value = _accountGeneration.value + 1L
            return true
        }
    }

    fun bumpGeneration() {
        _accountGeneration.value = _accountGeneration.value + 1L
    }

    fun removeInactiveAccount(context: Context, accountId: String): Boolean {
        init(context)
        val cleanId = sanitizeAccountId(accountId)
        if (ProcessSlot.isSlot || cleanId == _activeAccountId.value || cleanId == DEFAULT_ACCOUNT_ID) return false
        synchronized(this) {
            val filtered = _accounts.value.filterNot { it.id == cleanId }
            if (filtered.size == _accounts.value.size || filtered.isEmpty()) return false
            _accounts.value = filtered
            persistLocked(registryPrefs(context), filtered, _activeAccountId.value)
        }
        runCatching {
            val dir = File(context.applicationContext.filesDir, "accounts/$cleanId")
            if (dir.exists()) dir.deleteRecursively()
        }
        ACCOUNT_PREF_BASES.forEach { base ->
            runCatching {
                getScopedPreferences(context, base, cleanId).edit().clear().commit()
            }
        }
        return true
    }

    fun allocateNextAccountId(context: Context): String {
        init(context)
        synchronized(this) {
            val existing = _accounts.value
            val nextNum = existing.size + 1
            var candidateId = "acc_$nextNum"
            var bump = nextNum
            while (existing.any { it.id == candidateId }) {
                bump += 1
                candidateId = "acc_$bump"
            }
            return candidateId
        }
    }

    fun registerPreparedAccount(
        context: Context,
        accountId: String,
        label: String = "",
        ownJid: String = "",
        pushName: String = ""
    ): WuppAccount {
        init(context)
        check(ProcessSlot.isMain) { "Accounts are managed from the main process" }
        val cleanId = sanitizeAccountId(accountId)
        synchronized(this) {
            val existing = _accounts.value.toMutableList()
            existing.firstOrNull { it.id == cleanId }?.let { found ->
                val nextJid = ownJid.trim().ifBlank { found.ownJid }
                val nextPush = pushName.trim().ifBlank { found.pushName }
                val nextLabel = label.trim().ifBlank { found.label }
                val updatedAcc = found.copy(label = nextLabel, ownJid = nextJid, pushName = nextPush)
                val replaced = existing.map { if (it.id == cleanId) updatedAcc else it }
                _accounts.value = replaced
                persistLocked(registryPrefs(context), replaced, _activeAccountId.value)
                return updatedAcc
            }
            val now = System.currentTimeMillis()
            val cleanJid = ownJid.trim()
            val fallbackNum = existing.size + 1
            val phoneLabel = normalizeAccountPhoneDigits(cleanJid).takeIf { it.isNotBlank() }?.let { "+$it" }.orEmpty()
            val cleanLabel = label.trim()
                .ifBlank { phoneLabel }
                .ifBlank { appString(R.string.account_account, fallbackNum) }
            val created = WuppAccount(
                id = cleanId,
                label = cleanLabel,
                ownJid = cleanJid,
                pushName = pushName.trim(),
                createdAtMs = now,
                lastActiveAtMs = now
            )
            dataDir(context, created.id)
            existing += created
            _accounts.value = existing
            persistLocked(registryPrefs(context), existing, _activeAccountId.value)
            return created
        }
    }

    fun findAccountByIdentity(
        ownJid: String,
        ownLid: String = "",
        excludeAccountId: String? = null
    ): WuppAccount? {
        val cleanExclude = excludeAccountId?.let(::sanitizeAccountId)
        return _accounts.value.firstOrNull { acc ->
            (cleanExclude == null || acc.id != cleanExclude) &&
                isSameWhatsAppAccount(
                    sourceJid = acc.ownJid,
                    sourceLid = "",
                    linkedJid = ownJid,
                    linkedLid = ownLid
                )
        }
    }

    private fun registryPrefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(REGISTRY_PREFS, Context.MODE_PRIVATE)

    private fun persistLocked(
        prefs: SharedPreferences,
        accounts: List<WuppAccount>,
        activeId: String
    ) {
        // Only the main process owns the registry; an extra-account process keeps its changes
        // (a new push name, say) in memory so it never overwrites the main process's copy.
        if (ProcessSlot.isSlot) return
        prefs.edit()
            .putString(KEY_ACCOUNTS_JSON, encodeAccountsJson(accounts))
            .putString(KEY_ACTIVE_ACCOUNT_ID, activeId)
            .apply()
    }

    private fun defaultAccount(): WuppAccount =
        WuppAccount(
            id = DEFAULT_ACCOUNT_ID,
            label = appString(R.string.account_primary_account)
        )
}

internal sealed interface ViewOnceLinkResolution {
    data class SameAccount(val targetAccountId: String) : ViewOnceLinkResolution
    data class ExistingOtherAccount(val targetAccountId: String) : ViewOnceLinkResolution
    data class NewDifferentAccount(val newAccountId: String) : ViewOnceLinkResolution
}

internal fun normalizeAccountPhoneDigits(raw: String): String {
    val clean = raw.trim().lowercase()
    if (clean.isEmpty()) return ""
    if (clean.endsWith("@lid")) return ""
    val beforeAt = clean.substringBefore("@")
    val beforeDevice = beforeAt.substringBefore(":")
    val digits = beforeDevice.filter { it.isDigit() }
    return if (digits.length >= 6 && (clean.contains("@s.whatsapp.net") || clean.contains("@c.us") || !clean.contains("@"))) {
        digits
    } else {
        ""
    }
}

internal fun normalizeAccountLidDigits(raw: String): String {
    val clean = raw.trim().lowercase()
    if (!clean.endsWith("@lid")) return ""
    val beforeDevice = clean.substringBefore("@").substringBefore(":")
    return beforeDevice.filter { it.isDigit() }
}

internal fun isSameWhatsAppAccount(
    sourceJid: String,
    sourceLid: String,
    linkedJid: String,
    linkedLid: String
): Boolean {
    val sourcePn = normalizeAccountPhoneDigits(sourceJid)
    val linkedPn = normalizeAccountPhoneDigits(linkedJid)
    if (sourcePn.isNotEmpty() && linkedPn.isNotEmpty()) {
        return sourcePn == linkedPn
    }
    val sourceLidDigits = normalizeAccountLidDigits(sourceLid).ifEmpty { normalizeAccountLidDigits(sourceJid) }
    val linkedLidDigits = normalizeAccountLidDigits(linkedLid).ifEmpty { normalizeAccountLidDigits(linkedJid) }
    if (sourceLidDigits.isNotEmpty() && linkedLidDigits.isNotEmpty()) {
        return sourceLidDigits == linkedLidDigits
    }
    return false
}

internal fun resolveViewOnceLinkOutcome(
    sourceAccountId: String,
    sourceOwnJid: String,
    sourceOwnLid: String,
    linkedOwnJid: String,
    linkedOwnLid: String,
    stagingAccountId: String,
    existingAccounts: List<WuppAccount>
): ViewOnceLinkResolution {
    val cleanSourceId = sanitizeAccountId(sourceAccountId)
    val cleanStagingId = sanitizeAccountId(stagingAccountId)
    if (isSameWhatsAppAccount(sourceOwnJid, sourceOwnLid, linkedOwnJid, linkedOwnLid)) {
        return ViewOnceLinkResolution.SameAccount(cleanSourceId)
    }
    val existingMatch = existingAccounts.firstOrNull { acc ->
        acc.id != cleanSourceId &&
            acc.id != cleanStagingId &&
            isSameWhatsAppAccount(
                sourceJid = acc.ownJid,
                sourceLid = "",
                linkedJid = linkedOwnJid,
                linkedLid = linkedOwnLid
            )
    }
    if (existingMatch != null) {
        return ViewOnceLinkResolution.ExistingOtherAccount(existingMatch.id)
    }
    return ViewOnceLinkResolution.NewDifferentAccount(cleanStagingId)
}

internal fun sanitizeAccountId(raw: String): String {
    val cleaned = raw.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "_")
    return cleaned.ifBlank { AccountManager.DEFAULT_ACCOUNT_ID }
}

internal fun scopedPrefsName(baseName: String, accountId: String): String {
    val cleanId = sanitizeAccountId(accountId)
    return if (cleanId == AccountManager.DEFAULT_ACCOUNT_ID) {
        baseName
    } else {
        "${baseName}__acct_$cleanId"
    }
}

internal fun encodeAccountsJson(accounts: List<WuppAccount>): String {
    val arr = JSONArray()
    for (acc in accounts) {
        arr.put(
            JSONObject().apply {
                put("id", acc.id)
                put("label", acc.label)
                put("ownJid", acc.ownJid)
                put("pushName", acc.pushName)
                put("createdAtMs", acc.createdAtMs)
                put("lastActiveAtMs", acc.lastActiveAtMs)
                acc.color?.let { put("color", it) }
            }
        )
    }
    return arr.toString()
}

internal fun decodeAccountsJson(raw: String?): List<WuppAccount> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        val out = ArrayList<WuppAccount>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = sanitizeAccountId(obj.optString("id"))
            if (out.any { it.id == id }) continue
            out += WuppAccount(
                id = id,
                label = obj.optString("label").ifBlank { if (id == AccountManager.DEFAULT_ACCOUNT_ID) "Primary Account" else "Account" },
                ownJid = obj.optString("ownJid"),
                pushName = obj.optString("pushName"),
                createdAtMs = obj.optLong("createdAtMs", 0L),
                lastActiveAtMs = obj.optLong("lastActiveAtMs", 0L),
                color = if (obj.has("color")) obj.optLong("color").toInt() else null
            )
        }
        out
    }.getOrDefault(emptyList())
}
