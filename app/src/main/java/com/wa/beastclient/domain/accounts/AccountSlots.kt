package com.wa.beastclient.domain.accounts

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import com.wa.beastclient.core.slots.SlotControlReceiver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/**
 * Keeps every linked account connected at once in one unified inbox.
 *
 * The main process hosts the primary account and renders the unified inbox. Each additional
 * linked account runs in its own background process slot (see [ProcessSlot]) running the same
 * WhatsApp engine, syncing into its own Room database which the main process reads and merges.
 *
 * Slot processes never expose a separate home screen: they are only shown for a single chat
 * opened from the unified inbox (or its notification), or transiently while linking an extra
 * account.
 *
 * The slot table lives in a small file instead of SharedPreferences, because SharedPreferences
 * caches per process and a slot that starts up must always read the current table.
 */
object AccountSlots {
    private const val TAG = "AccountSlots"
    private const val SLOTS_FILE = "account_slots.json"
    /** Written in an account folder when that account was logged out while in a slot. */
    private const val LOGGED_OUT_MARKER = "slot_logged_out"
    /** Written in an account folder while its slot is open to scan QR / pair by phone. */
    private const val LINKING_MARKER = "slot_linking"
    /** Key in the slot table file naming the main process's account. */
    private const val MAIN_KEY = "main"
    private const val RELEASE_WAIT_MS = 6_000L
    private const val LINKING_GRACE_MS = 20_000L

    private val mutex = Mutex()

    /**
     * Accounts the main process is taking over right now (e.g. removing or migrating). Kept out
     * of the slots until the hand-over finishes, so a reconcile can't restart them meanwhile.
     */
    private val claimedByMain = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _hostedAccounts = MutableStateFlow<Map<Int, String>>(emptyMap())
    /** Slot number -> account id, as last written by the main process. */
    val hostedAccounts: StateFlow<Map<Int, String>> = _hostedAccounts.asStateFlow()

    @Volatile
    private var loaded = false

    fun load(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val appCtx = context.applicationContext
            _hostedAccounts.value = readTable(appCtx)
            loaded = true
        }
    }

    /** The account this slot process serves, or null when the slot has none (it must then exit). */
    fun accountForSlot(context: Context, slot: Int): String? = readTable(context.applicationContext)[slot]

    /** The main process's account, as it was when the main process last wrote the table. */
    fun mainAccountId(context: Context): String? = runCatching {
        val file = tableFile(context.applicationContext)
        if (!file.exists()) return null
        JSONObject(file.readText()).optString(MAIN_KEY).trim().takeIf { it.isNotEmpty() }
    }.getOrNull()

    fun slotForAccount(accountId: String): Int? =
        _hostedAccounts.value.entries.firstOrNull { it.value == accountId }?.key

    // ---- Logged-out and linking markers ----

    /** Called by a slot whose account got logged out, so the main process stops restarting it. */
    fun markLoggedOut(context: Context, accountId: String) {
        runCatching { File(AccountManager.dataDir(context, accountId), LOGGED_OUT_MARKER).writeText("1") }
    }

    fun clearLoggedOut(context: Context, accountId: String) {
        runCatching { File(AccountManager.dataDir(context, accountId), LOGGED_OUT_MARKER).delete() }
    }

    fun markLinking(context: Context, accountId: String) {
        runCatching {
            File(AccountManager.dataDir(context, accountId), LINKING_MARKER)
                .writeText(System.currentTimeMillis().toString())
        }
    }

    fun clearLinking(context: Context, accountId: String) {
        runCatching { File(AccountManager.dataDir(context, accountId), LINKING_MARKER).delete() }
    }

    fun isLinking(context: Context, accountId: String): Boolean =
        File(AccountManager.dataDir(context, accountId), LINKING_MARKER).exists()

    private fun isLinkingFresh(context: Context, accountId: String): Boolean {
        val file = File(AccountManager.dataDir(context, accountId), LINKING_MARKER)
        if (!file.exists()) return false
        val startedAt = runCatching { file.readText().trim().toLong() }.getOrDefault(0L)
        return startedAt > 0L && (System.currentTimeMillis() - startedAt) in 0L..LINKING_GRACE_MS
    }

    fun hasSavedSession(context: Context, accountId: String): Boolean {
        val dir = AccountManager.dataDir(context, accountId)
        return File(dir, "wa_rust.db").exists() && !File(dir, LOGGED_OUT_MARKER).exists()
    }

    /**
     * Whether [accountId] may run in a slot: it either has a saved session (and wasn't logged out)
     * or is actively open in link-account mode so the user can pair it.
     */
    fun canHost(context: Context, accountId: String): Boolean =
        hasSavedSession(context, accountId) || isLinking(context, accountId)

    // ---- Reconcile ----

    fun reconcileAsync(context: Context) {
        if (!ProcessSlot.isMain) return
        val appCtx = context.applicationContext
        scope.launch { runCatching { reconcile(appCtx) }.onFailure { Log.w(TAG, "reconcile failed: ${it.message}") } }
    }

    /**
     * Makes the running slots match what should run: every linked account except the main one
     * gets a slot (up to [ProcessSlot.MAX_SLOTS], most recently used first) while the unified
     * inbox is on. Slots whose account left, got logged out or became the main account stop.
     */
    suspend fun reconcile(context: Context) {
        if (!ProcessSlot.isMain) return
        val appCtx = context.applicationContext
        AccountManager.init(appCtx)
        load(appCtx)
        mutex.withLock {
            val desired = desiredHostedAccounts(appCtx)
            val table = readTable(appCtx).toMutableMap()

            // Stop slots that no longer belong.
            val toStop = table.filter { (_, acc) -> acc !in desired }
            for ((slot, _) in toStop) {
                table.remove(slot)
                writeTable(appCtx, table)
                stopSlotLocked(appCtx, slot)
            }

            // Give each wanted account a slot.
            for (acc in desired) {
                if (table.containsValue(acc)) continue
                val free = (1..ProcessSlot.MAX_SLOTS).firstOrNull { it !in table.keys } ?: break
                // A slot process left over from an earlier assignment would still hold the old
                // account in memory; make sure it is gone before the slot gets a new account.
                if (isSlotProcessAlive(appCtx, free)) stopSlotLocked(appCtx, free)
                table[free] = acc
            }
            writeTable(appCtx, table)

            for ((slot, _) in table) {
                if (!isSlotProcessAlive(appCtx, slot)) startSlot(appCtx, slot)
            }
        }
    }

    /**
     * Frees [accountId] from its slot before the main process uses it (switching to it, re-linking
     * it, or deleting it). Waits until the slot's session is closed.
     */
    suspend fun releaseAccount(context: Context, accountId: String) {
        if (!ProcessSlot.isMain) return
        val appCtx = context.applicationContext
        load(appCtx)
        claimedByMain.add(accountId)
        mutex.withLock {
            val table = readTable(appCtx).toMutableMap()
            val slot = table.entries.firstOrNull { it.value == accountId }?.key ?: return
            table.remove(slot)
            writeTable(appCtx, table)
            stopSlotLocked(appCtx, slot)
        }
        // The slot wrote that account's own settings files; drop this process's older copies.
        AccountManager.reloadScopedPreferences(appCtx, accountId)
    }

    /** Ends a hand-over started by [releaseAccount] (call once the main process switched, or gave up). */
    fun finishClaim(accountId: String) {
        claimedByMain.remove(accountId)
    }

    private fun desiredHostedAccounts(context: Context): List<String> {
        val activeId = AccountManager.activeAccountId.value
        val table = readTable(context)
        return AccountManager.accounts.value
            .asSequence()
            .filter { it.id != activeId && it.id !in claimedByMain }
            .filter { acc ->
                if (hasSavedSession(context, acc.id)) {
                    true
                } else if (isLinking(context, acc.id)) {
                    // Keep a linking slot alive while its process is running or just starting up.
                    val assignedSlot = table.entries.firstOrNull { it.value == acc.id }?.key
                    val alive = (assignedSlot != null && isSlotProcessAlive(context, assignedSlot)) ||
                        isLinkingFresh(context, acc.id)
                    if (!alive) clearLinking(context, acc.id)
                    alive
                } else {
                    false
                }
            }
            .sortedByDescending { it.lastActiveAtMs }
            .take(ProcessSlot.MAX_SLOTS)
            .map { it.id }
            .toList()
    }

    // ---- Starting and stopping slot processes ----

    private fun startSlot(context: Context, slot: Int) {
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, ProcessSlot.serviceClass(slot)))
        }.onFailure {
            // Android 12+ refuses to start a foreground service from the background unless the
            // app is exempt (battery optimisation off, boot, visible UI). The next app open or
            // watchdog run tries again.
            Log.w(TAG, "Could not start slot $slot yet: ${it.message}")
        }
    }

    private suspend fun stopSlotLocked(context: Context, slot: Int) {
        if (!isSlotProcessAlive(context, slot)) return
        runCatching {
            context.sendBroadcast(
                Intent(context, ProcessSlot.controlReceiverClass(slot)).setAction(SlotControlReceiver.ACTION_RELEASE)
            )
        }
        val deadline = System.currentTimeMillis() + RELEASE_WAIT_MS
        while (System.currentTimeMillis() < deadline) {
            if (!isSlotProcessAlive(context, slot)) return
            delay(120)
        }
        // The slot didn't exit in time: end it so the account can't end up connected twice.
        slotProcessPid(context, slot)?.let { pid ->
            Log.w(TAG, "Slot $slot did not exit in time; killing pid $pid")
            android.os.Process.killProcess(pid)
        }
        val hardDeadline = System.currentTimeMillis() + 2_000L
        while (System.currentTimeMillis() < hardDeadline && isSlotProcessAlive(context, slot)) delay(100)
    }

    fun isSlotProcessAlive(context: Context, slot: Int): Boolean = slotProcessPid(context, slot) != null

    private fun slotProcessPid(context: Context, slot: Int): Int? {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
        val name = ProcessSlot.processNameFor(context, slot)
        return runCatching { am.runningAppProcesses.orEmpty().firstOrNull { it.processName == name }?.pid }.getOrNull()
    }

    // ---- Opening another account's screens ----

    /** Opens [chatJid] of [accountId] in that account's own process. False if it has no slot. */
    fun openChat(context: Context, accountId: String, chatJid: String): Boolean {
        val slot = slotForAccount(accountId) ?: return false
        val intent = Intent(context, ProcessSlot.mainActivityClass(slot)).apply {
            putExtra("open_chat_jid", chatJid)
            putExtra(com.wa.beastclient.core.shortcuts.AppShortcutManager.EXTRA_SHORTCUT_ACCOUNT_ID, accountId)
            putExtra(EXTRA_FINISH_WITH_CHAT, true)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * Opens the Link Device flow for [accountId] inside a dedicated slot process so the user can
     * link an additional account without switching or disconnecting the unified inbox.
     */
    suspend fun openLinkAccount(context: Context, accountId: String, label: String): Boolean {
        if (!ProcessSlot.isMain) return false
        val appCtx = context.applicationContext
        AccountManager.init(appCtx)
        load(appCtx)
        val assignedSlot = mutex.withLock {
            val table = readTable(appCtx).toMutableMap()
            clearLoggedOut(appCtx, accountId)
            markLinking(appCtx, accountId)
            val existingSlot = table.entries.firstOrNull { it.value == accountId }?.key
            val targetSlot = existingSlot ?: (1..ProcessSlot.MAX_SLOTS).firstOrNull { it !in table.keys }
            if (targetSlot == null) {
                clearLinking(appCtx, accountId)
                return false
            }
            if (existingSlot == null && isSlotProcessAlive(appCtx, targetSlot)) {
                stopSlotLocked(appCtx, targetSlot)
            }
            table[targetSlot] = accountId
            writeTable(appCtx, table)
            targetSlot
        }
        val intent = Intent(context, ProcessSlot.mainActivityClass(assignedSlot)).apply {
            putExtra(EXTRA_LINK_ACCOUNT_ONLY, true)
            putExtra(EXTRA_LINK_ACCOUNT_LABEL, label)
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /** Set on a slot activity opened for one chat: closing that chat returns to the inbox. */
    const val EXTRA_FINISH_WITH_CHAT = "wupp_slot_finish_with_chat"

    /** Set on a slot activity opened only to link/pair an extra account. */
    const val EXTRA_LINK_ACCOUNT_ONLY = "wupp_slot_link_account_only"
    const val EXTRA_LINK_ACCOUNT_LABEL = "wupp_slot_link_account_label"

    // ---- Slot table file ----

    private fun tableFile(context: Context) = File(context.filesDir, SLOTS_FILE)

    private fun readTable(context: Context): Map<Int, String> = runCatching {
        val file = tableFile(context)
        if (!file.exists()) return emptyMap()
        val obj = JSONObject(file.readText())
        buildMap {
            for (key in obj.keys()) {
                val slot = key.toIntOrNull() ?: continue
                if (slot !in 1..ProcessSlot.MAX_SLOTS) continue
                val acc = obj.optString(key).trim()
                if (acc.isNotEmpty()) put(slot, sanitizeAccountId(acc))
            }
        }
    }.getOrDefault(emptyMap())

    private fun writeTable(context: Context, table: Map<Int, String>) {
        val obj = JSONObject()
        table.toSortedMap().forEach { (slot, acc) -> obj.put(slot.toString(), acc) }
        obj.put(MAIN_KEY, AccountManager.activeAccountId.value)
        val file = tableFile(context)
        val tmp = File(file.parentFile, "$SLOTS_FILE.tmp")
        runCatching {
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(file)) {
                file.writeText(obj.toString())
                tmp.delete()
            }
        }
        _hostedAccounts.value = table.toMap()
    }
}
