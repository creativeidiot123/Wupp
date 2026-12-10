package com.wa.beastclient.core.slots

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wa.beastclient.BubbleChatActivity
import com.wa.beastclient.MainActivity
import com.wa.beastclient.core.calling.CallForegroundService
import com.wa.beastclient.core.service.NotificationActionReceiver
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.AccountSlots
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

/**
 * Runs in the main process to receive account identity updates and cancelled link attempts from
 * extra-account slot processes, keeping the unified inbox registry immediately in sync.
 */
class MainAccountSyncReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ProcessSlot.isMain) return
        val appCtx = context.applicationContext
        val accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID)?.trim().orEmpty()
        if (accountId.isBlank()) return
        when (intent.action) {
            ACTION_SLOT_IDENTITY_UPDATED -> {
                val ownJid = intent.getStringExtra(EXTRA_OWN_JID).orEmpty()
                val pushName = intent.getStringExtra(EXTRA_PUSH_NAME).orEmpty()
                val loggedOut = intent.getBooleanExtra(EXTRA_LOGGED_OUT, false)
                AccountManager.applySlotIdentity(
                    context = appCtx,
                    accountId = accountId,
                    ownJid = ownJid,
                    pushName = pushName,
                    loggedOut = loggedOut
                )
                if (!loggedOut && ownJid.isNotBlank()) {
                    AccountSlots.clearLinking(appCtx, accountId)
                    AccountSlots.clearLoggedOut(appCtx, accountId)
                }
                AccountSlots.reconcileAsync(appCtx)
            }
            ACTION_SLOT_LINK_CANCELLED -> {
                AccountSlots.clearLinking(appCtx, accountId)
                AccountSlots.reconcileAsync(appCtx)
            }
        }
    }

    companion object {
        const val ACTION_SLOT_IDENTITY_UPDATED = "com.wupp.app.action.SLOT_IDENTITY_UPDATED"
        const val ACTION_SLOT_LINK_CANCELLED = "com.wupp.app.action.SLOT_LINK_CANCELLED"
        const val EXTRA_ACCOUNT_ID = "account_id"
        const val EXTRA_OWN_JID = "own_jid"
        const val EXTRA_PUSH_NAME = "push_name"
        const val EXTRA_LOGGED_OUT = "logged_out"

        fun notifyIdentityUpdated(
            context: Context,
            accountId: String,
            ownJid: String,
            pushName: String,
            loggedOut: Boolean
        ) {
            runCatching {
                context.applicationContext.sendBroadcast(
                    Intent(context.applicationContext, MainAccountSyncReceiver::class.java).apply {
                        action = ACTION_SLOT_IDENTITY_UPDATED
                        putExtra(EXTRA_ACCOUNT_ID, accountId)
                        putExtra(EXTRA_OWN_JID, ownJid)
                        putExtra(EXTRA_PUSH_NAME, pushName)
                        putExtra(EXTRA_LOGGED_OUT, loggedOut)
                    }
                )
            }
        }

        fun notifyLinkCancelled(context: Context, accountId: String) {
            runCatching {
                context.applicationContext.sendBroadcast(
                    Intent(context.applicationContext, MainAccountSyncReceiver::class.java).apply {
                        action = ACTION_SLOT_LINK_CANCELLED
                        putExtra(EXTRA_ACCOUNT_ID, accountId)
                    }
                )
            }
        }
    }
}
