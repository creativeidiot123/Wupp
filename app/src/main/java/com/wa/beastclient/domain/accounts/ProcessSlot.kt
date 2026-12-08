package com.wa.beastclient.domain.accounts

import android.app.Application
import android.content.Context
import android.os.Build
import java.io.File

/**
 * Which Android process this code runs in.
 *
 * Slot 0 is the main process: the app you open from the launcher, holding the account you picked
 * as active. Slots 1..[MAX_SLOTS] are extra processes (`:acct1`, `:acct2`, ...), each keeping one
 * more linked account connected for the unified inbox. Every slot runs the same service, chat
 * screen and receivers as the main process, so each account keeps the full, tested single-account
 * code path; the manifest declares a copy of each of those components per slot.
 */
object ProcessSlot {
    const val MAX_SLOTS = 3
    private const val SLOT_PROCESS_PREFIX = ":acct"

    @Volatile
    var index: Int = 0
        private set

    @Volatile
    private var detected = false

    val isSlot: Boolean get() = index > 0
    val isMain: Boolean get() = index == 0

    /** Reads the process name once. Called first thing in Application.attachBaseContext. */
    fun init(context: Context) {
        if (detected) return
        index = slotFromProcessName(currentProcessName(context), context.packageName)
        detected = true
    }

    fun processNameFor(context: Context, slot: Int): String =
        if (slot <= 0) context.packageName else "${context.packageName}$SLOT_PROCESS_PREFIX$slot"

    internal fun slotFromProcessName(processName: String?, packageName: String): Int {
        val name = processName?.trim().orEmpty()
        if (name.isEmpty() || name == packageName) return 0
        val suffix = name.removePrefix(packageName)
        if (!suffix.startsWith(SLOT_PROCESS_PREFIX)) return 0
        val n = suffix.removePrefix(SLOT_PROCESS_PREFIX).toIntOrNull() ?: return 0
        return if (n in 1..MAX_SLOTS) n else 0
    }

    private fun currentProcessName(context: Context): String? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { Application.getProcessName() }.getOrNull()?.let { return it }
        }
        return runCatching {
            File("/proc/self/cmdline").readBytes()
                .takeWhile { it != 0.toByte() }
                .toByteArray()
                .toString(Charsets.UTF_8)
        }.getOrNull() ?: context.packageName
    }

    // Component classes for a slot. Slot 0 uses the plain classes; the code that builds intents
    // asks here so a notification posted by account 2 opens account 2's own process.

    fun serviceClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotRealtimeService1::class.java
        2 -> com.wa.beastclient.core.slots.SlotRealtimeService2::class.java
        3 -> com.wa.beastclient.core.slots.SlotRealtimeService3::class.java
        else -> com.wa.beastclient.core.service.WaRealtimeService::class.java
    }

    fun mainActivityClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotMainActivity1::class.java
        2 -> com.wa.beastclient.core.slots.SlotMainActivity2::class.java
        3 -> com.wa.beastclient.core.slots.SlotMainActivity3::class.java
        else -> com.wa.beastclient.MainActivity::class.java
    }

    fun bubbleActivityClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotBubbleChatActivity1::class.java
        2 -> com.wa.beastclient.core.slots.SlotBubbleChatActivity2::class.java
        3 -> com.wa.beastclient.core.slots.SlotBubbleChatActivity3::class.java
        else -> com.wa.beastclient.BubbleChatActivity::class.java
    }

    fun callActivityClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotCallActivity1::class.java
        2 -> com.wa.beastclient.core.slots.SlotCallActivity2::class.java
        3 -> com.wa.beastclient.core.slots.SlotCallActivity3::class.java
        else -> com.wa.beastclient.ui.calling.CallActivity::class.java
    }

    fun callServiceClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotCallForegroundService1::class.java
        2 -> com.wa.beastclient.core.slots.SlotCallForegroundService2::class.java
        3 -> com.wa.beastclient.core.slots.SlotCallForegroundService3::class.java
        else -> com.wa.beastclient.core.calling.CallForegroundService::class.java
    }

    fun notificationReceiverClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotNotificationActionReceiver1::class.java
        2 -> com.wa.beastclient.core.slots.SlotNotificationActionReceiver2::class.java
        3 -> com.wa.beastclient.core.slots.SlotNotificationActionReceiver3::class.java
        else -> com.wa.beastclient.core.service.NotificationActionReceiver::class.java
    }

    fun scheduledReceiverClass(slot: Int = index): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotScheduledMessageReceiver1::class.java
        2 -> com.wa.beastclient.core.slots.SlotScheduledMessageReceiver2::class.java
        3 -> com.wa.beastclient.core.slots.SlotScheduledMessageReceiver3::class.java
        else -> com.wa.beastclient.domain.scheduling.ScheduledMessageReceiver::class.java
    }

    fun controlReceiverClass(slot: Int): Class<*> = when (slot) {
        1 -> com.wa.beastclient.core.slots.SlotControlReceiver1::class.java
        2 -> com.wa.beastclient.core.slots.SlotControlReceiver2::class.java
        3 -> com.wa.beastclient.core.slots.SlotControlReceiver3::class.java
        else -> throw IllegalArgumentException("slot $slot has no control receiver")
    }

    /**
     * Key a chat notification id is made from. Two accounts can share a chat (same contact or
     * group), so slots mix the slot number in and the two notifications never replace each other.
     * The main process keeps the bare JID, so ids on single-account installs don't change.
     */
    fun notificationKey(chatJid: String, slot: Int = index): String =
        if (slot <= 0) chatJid else "slot$slot|$chatJid"
}
