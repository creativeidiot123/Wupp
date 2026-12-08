package com.wa.beastclient

import android.app.Application
import android.content.Context
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.gif.GifDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.wa.beastclient.core.calling.CallStateManager
import com.wa.beastclient.core.logging.AppLogManager
import com.wa.beastclient.core.service.WaRealtimeService
import com.wa.beastclient.data.db.WaUiDatabase
import com.wa.beastclient.data.media.EagerMediaVault
import com.wa.beastclient.data.media.SoundPoolManager
import com.wa.beastclient.domain.security.AppLockManager
import com.wa.beastclient.domain.stealth.StealthMatrixManager
import com.wa.beastclient.ui.theme.LocaleHelper
import com.wa.beastclient.core.i18n.AppStrings
import com.wa.beastclient.domain.accounts.AccountManager
import com.wa.beastclient.domain.accounts.AccountSlots
import com.wa.beastclient.domain.accounts.ProcessSlot
import com.wa.beastclient.domain.accounts.SlotSharedPreferences
import android.content.SharedPreferences

class WaBeastApp : Application(), SingletonImageLoader.Factory {
    override fun attachBaseContext(base: Context) {
        // First: everything below may depend on which account process this is.
        ProcessSlot.init(base)
        AppStrings.init(base)
        super.attachBaseContext(LocaleHelper.wrapContext(base))
    }

    private val slotPrefs = java.util.concurrent.ConcurrentHashMap<String, SharedPreferences>()

    /**
     * In an extra-account process, app-wide settings files get a private write overlay so this
     * process never overwrites what the main process saved (see SlotSharedPreferences). Files
     * that belong to this process's own account are used directly.
     */
    override fun getSharedPreferences(name: String?, mode: Int): SharedPreferences {
        if (!ProcessSlot.isSlot || name == null || AccountManager.isAccountScopedPrefsName(name)) {
            return super.getSharedPreferences(name, mode)
        }
        return slotPrefs.getOrPut(name) {
            SlotSharedPreferences(
                base = super.getSharedPreferences(name, mode),
                overlay = super.getSharedPreferences(SlotSharedPreferences.overlayName(name, ProcessSlot.index), mode)
            )
        }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(
                    OkHttpNetworkFetcherFactory(
                        callFactory = { com.wa.beastclient.core.network.WuppHttpClient.shared }
                    )
                )
                if (Build.VERSION.SDK_INT >= 28) {
                    add(AnimatedImageDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) enableStrictModeLogging()
        AppLogManager.installCrashHandler(this)
        AccountSlots.load(this)
        AccountManager.init(this)
        // An extra-account process whose account was taken back by the main process: touch no
        // account data; its service and screens close themselves right away.
        if (ProcessSlot.isSlot && AccountManager.slotOrphaned) return
        registerActivityLifecycleCallbacks(com.wa.beastclient.core.service.AppVisibilityTracker)
        EagerMediaVault.ensureDirectories(this)
        StealthMatrixManager.init(this)
        AppLockManager.init(this)
        // Loading the six UI sounds decodes audio files. Do it off the main thread so the first
        // frame isn't waiting on it; play calls before it finishes are simply silent.
        val appCtx = applicationContext
        Thread({ SoundPoolManager.init(appCtx) }, "wupp-sound-init").apply { priority = Thread.MIN_PRIORITY }.start()
        com.wa.beastclient.domain.scheduling.ScheduledMessageManager.init(this)
        WaUiDatabase.getInstance(this)
    }

    /**
     * Debug builds log (never crash) whenever the main thread touches disk or network, or a
     * closeable/activity leaks. Each of those is a frame that can stutter.
     */
    private fun enableStrictModeLogging() {
        android.os.StrictMode.setThreadPolicy(
            android.os.StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .detectCustomSlowCalls()
                .penaltyLog()
                .build()
        )
        android.os.StrictMode.setVmPolicy(
            android.os.StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build()
        )
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        CallStateManager.onTrimMemory(level)
    }
}
