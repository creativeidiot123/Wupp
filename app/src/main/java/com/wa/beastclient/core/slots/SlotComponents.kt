package com.wa.beastclient.core.slots

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wa.beastclient.BubbleChatActivity
import com.wa.beastclient.MainActivity
import com.wa.beastclient.core.calling.CallForegroundService
import com.wa.beastclient.core.service.NotificationActionReceiver
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.accounts.ProcessSlot
import com.wa.beastclient.domain.scheduling.ScheduledMessageReceiver
import com.wa.beastclient.ui.calling.CallActivity

/*
 * Copies of the per-account components, one set per extra-account process (see ProcessSlot).
 * They add nothing: the manifest puts each one in its own `:acctN` process, and that is all it
 * takes for one more account to run the normal single-account code next to the main one.
 */

class SlotRealtimeService1 : WaRealtimeService()
class SlotRealtimeService2 : WaRealtimeService()
class SlotRealtimeService3 : WaRealtimeService()

class SlotMainActivity1 : MainActivity()
class SlotMainActivity2 : MainActivity()
class SlotMainActivity3 : MainActivity()

class SlotBubbleChatActivity1 : BubbleChatActivity()
class SlotBubbleChatActivity2 : BubbleChatActivity()
class SlotBubbleChatActivity3 : BubbleChatActivity()

class SlotCallActivity1 : CallActivity()
class SlotCallActivity2 : CallActivity()
class SlotCallActivity3 : CallActivity()

class SlotCallForegroundService1 : CallForegroundService()
class SlotCallForegroundService2 : CallForegroundService()
class SlotCallForegroundService3 : CallForegroundService()

class SlotNotificationActionReceiver1 : NotificationActionReceiver()
class SlotNotificationActionReceiver2 : NotificationActionReceiver()
class SlotNotificationActionReceiver3 : NotificationActionReceiver()

class SlotScheduledMessageReceiver1 : ScheduledMessageReceiver()
class SlotScheduledMessageReceiver2 : ScheduledMessageReceiver()
class SlotScheduledMessageReceiver3 : ScheduledMessageReceiver()

/**
 * Lets the main process stop an extra-account process cleanly: the WhatsApp session is closed
 * properly (no half-written database, no dangling socket) before the process exits. The main
 * process waits for this before it connects the same account itself, so one account is never
 * connected twice at once.
 */
open class SlotControlReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ProcessSlot.isSlot || intent.action != ACTION_RELEASE) return
        val pending = goAsync()
        val appCtx = context.applicationContext
        Thread({
            try {
                WaRealtimeService.prepareSlotProcessExit(appCtx)
            } catch (_: Throwable) {
            } finally {
                pending.finish()
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }, "wupp-slot-release").start()
    }

    companion object {
        const val ACTION_RELEASE = "com.wupp.app.action.SLOT_RELEASE"
    }
}

class SlotControlReceiver1 : SlotControlReceiver()
class SlotControlReceiver2 : SlotControlReceiver()
class SlotControlReceiver3 : SlotControlReceiver()
