package com.wupp.next

import android.app.*
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.os.SystemClock.elapsedRealtime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

// A single process owner survives the last Activity. Only the debug manifest installs it.
class WebApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val sessions by lazy { LinkedAccounts(this, scope, host) }
    internal val host by lazy { WebHost(this, scope) }

    override fun onCreate() {
        super.onCreate()
        registerActivityLifecycleCallbacks(host)
    }
}

internal fun linkedAccounts(app: Application) = (app as WebApp).sessions

internal class WebHost(private val app: Application, private val scope: CoroutineScope) :
    Application.ActivityLifecycleCallbacks {
    private var started = 0
    private val visible = MutableStateFlow(false)
    private val switches = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val service = Intent(app, WebService::class.java)
    private var requested = false
    private val unavailable = MutableStateFlow(false)
    val limited = unavailable.asStateFlow()

    override fun onActivityStarted(activity: Activity) {
        if (activity is MainActivity && ++started == 1) visible.value = true
    }

    override fun onActivityStopped(activity: Activity) {
        if (activity is MainActivity && --started == 0 && !activity.isChangingConfigurations) visible.value = false
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit

    fun watch(accounts: Flow<List<AccountState>>) {
        val active = accounts.map { it.isNotEmpty() }.distinctUntilChanged()
        scope.launch {
            active.collectLatest { linked ->
                if (!linked) return@collectLatest
                val manager = app.getSystemService(ConnectivityManager::class.java) ?: return@collectLatest
                val callback = object : ConnectivityManager.NetworkCallback() {
                    private var previous: Network? = null
                    override fun onAvailable(network: Network) {
                        if (previous != null && previous != network) switches.tryEmit(Unit)
                        previous = network
                    }
                }
                try {
                    manager.registerDefaultNetworkCallback(callback)
                } catch (_: SecurityException) {
                    return@collectLatest
                } catch (_: RuntimeException) {
                    // Android may reject a registration at its per-UID callback limit.
                    return@collectLatest
                }
                try { awaitCancellation() } finally { manager.unregisterNetworkCallback(callback) }
            }
        }
        scope.launch {
            combine(active, visible) { linked, foreground -> linked to foreground }.collect { (linked, foreground) ->
                if (!linked) {
                    if (requested) app.stopService(service)
                    requested = false
                    unavailable.value = false
                } else if (foreground && !requested) {
                    requested = try {
                        app.startForegroundService(service) != null
                    } catch (_: IllegalStateException) {
                        false
                    } catch (_: SecurityException) {
                        false
                    }
                    unavailable.value = !requested
                }
            }
        }
    }

    fun serviceDenied() {
        requested = false
        unavailable.value = true
    }

    suspend fun observe(web: WebConnection): Unit = coroutineScope {
        launch {
            web.state.map { it == WebState.Online }.distinctUntilChanged().collectLatest { online ->
                if (online) web.followVisibility(visible)
            }
        }
        val gate = SwitchGate(elapsedRealtime())
        switches.collect {
            if (gate.accept(elapsedRealtime(), web.state.value == WebState.Online)) web.network(2)
        }
    }
}

// Going away waits, so quick app switches don't send a burst of presence updates.
// A return within the wait cancels it without sending anything.
internal suspend fun WebConnection.followVisibility(visible: Flow<Boolean>, awayAfterMs: Long = 5_000) {
    var sent: Boolean? = null
    visible.collectLatest { shown ->
        if (shown == sent) return@collectLatest
        if (!shown) delay(awayAfterMs)
        // A cancelled JNI call may already have reached the server. The next
        // visibility change must correct it even if we never saw the result.
        sent = null
        if (network(if (shown) 1 else 0)) sent = shown
    }
}

internal class SwitchGate(private val opened: Long) {
    private var last: Long? = null
    fun accept(now: Long, online: Boolean): Boolean {
        if (!online || now - opened < 4000 || last?.let { now - it < 20000 } == true) return false
        last = now
        return true
    }
}

// The system grant keeps the process eligible for messaging. It never opens a second socket.
class WebService : Service() {
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = "linked_accounts"
        val title = getString(R.string.link_service)
        val open = PendingIntent.getActivity(this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        try {
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(
                NotificationChannel(channel, title, NotificationManager.IMPORTANCE_LOW))
            startForeground(1, Notification.Builder(this, channel)
                .setSmallIcon(android.R.drawable.stat_notify_chat)
                .setContentTitle(title).setOngoing(true).setContentIntent(open).build())
        } catch (_: SecurityException) {
            denied(startId)
        } catch (_: IllegalStateException) {
            denied(startId)
        }
        return START_NOT_STICKY
    }

    private fun denied(id: Int) {
        (application as WebApp).host.serviceDenied()
        stopSelf(id)
    }
}
