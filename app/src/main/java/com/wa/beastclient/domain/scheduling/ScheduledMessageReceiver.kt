package com.wa.beastclient.domain.scheduling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.ProcessSlot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Triggered by [android.app.AlarmManager] when a scheduled message is due.
 */
open class ScheduledMessageReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        // An extra-account process with no account left (unified inbox): nothing to send here.
        if (ProcessSlot.isSlot && AccountManager.slotOrphaned) return
        val appCtx = context.applicationContext
        Log.i(TAG, "ScheduledMessageReceiver woke up for alarm action=${intent?.action}")

        // Ensure background service is running so connection is active
        WaRealtimeService.ensureStarted(appCtx)

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                ScheduledMessageManager.processDueMessages(appCtx)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "ScheduledMsgReceiver"
        const val ACTION_FIRE_SCHEDULED = "com.wa.beastclient.action.FIRE_SCHEDULED"
    }
}
