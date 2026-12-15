package com.wupp.next

import android.content.Context
import androidx.annotation.Keep
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

@Keep
internal object WebNative {
    init { System.loadLibrary("wupp_web") }

    external fun open(slot: Int, root: String, callbacks: WebCallbacks): Long
    external fun start(slot: Int, handle: Long): Int
    external fun close(slot: Int, handle: Long, unlink: Boolean): Int
    external fun send(slot: Int, handle: Long, chat: String, id: String, text: String): Int
}

internal sealed interface WebState {
    object Fresh : WebState
    object Waiting : WebState
    object PairFailed : WebState
    object Restored : WebState
    // Keep the QR payload out of generated toString(), logs and saved state.
    class Pairing(val code: String, val expiresAt: Long) : WebState
    object Online : WebState
    object Offline : WebState
    class Restricted(val until: Long) : WebState
    object StorageFailure : WebState
    object Closed : WebState
}

// Each generation has a fresh callback object. Native delivery runs on a blocking worker.
// The worker reports success to the SDK only after the Room transaction returns.
@Keep
internal class WebCallbacks(store: ChatStore? = null) {
    @Volatile private var target = store
    @Volatile var owner: String? = null
        private set

    fun attach(store: ChatStore) {
        check(target == null)
        target = store
    }

    private val current = MutableStateFlow<WebState>(WebState.Offline)
    val state = current.asStateFlow()
    private val commits = Mutex()

    @Synchronized
    fun update(code: Int, deadline: Long, payload: String) {
        val previous = current.value
        if (previous == WebState.Closed || previous == WebState.StorageFailure ||
            previous is WebState.Restricted || previous == WebState.PairFailed) return
        if (code == 0 || code == 1) {
            owner = payload.takeIf { it.matches(Regex("[a-f0-9]{64}")) }
        }
        current.value = when (code) {
            0 -> WebState.Fresh
            1 -> WebState.Restored
            2 -> when (previous) {
                WebState.Fresh, WebState.Waiting, is WebState.Pairing -> WebState.Pairing(payload, deadline)
                else -> WebState.PairFailed
            }
            3 -> WebState.Online
            4 -> when (previous) {
                WebState.Fresh, WebState.Waiting, is WebState.Pairing -> WebState.Waiting
                else -> WebState.Offline
            }
            5 -> WebState.Restricted(deadline)
            7 -> WebState.Restored
            8 -> WebState.PairFailed
            else -> WebState.StorageFailure
        }
    }

    fun commit(bytes: ByteArray): Boolean = runBlocking {
        commits.withLock {
            if (state.value == WebState.Closed) return@withLock false
            val events = decodeBatch(bytes) ?: return@withLock false
            val store = target ?: return@withLock false
            store.receive(events, SystemClock.now())
            true
        }
    }

    suspend fun retire() = commits.withLock {
        synchronized(this) { current.value = WebState.Closed }
        target = null
    }
}

internal enum class Submission { Rejected, Submitted, Unknown }
internal enum class Shutdown { Closed, LocalOnly, Failed }

internal interface WebConnection {
    val accountId: String
    val store: ChatStore
    val state: kotlinx.coroutines.flow.StateFlow<WebState>
    suspend fun start(): Boolean
    suspend fun submit(key: ThreadKey, id: String): Submission
    suspend fun unlink(): Shutdown
}

internal class WebSession private constructor(
    private val slot: Int,
    override val accountId: String,
    private val handle: Long,
    override val store: ChatStore,
    private val callbacks: WebCallbacks,
) : WebConnection {
    override val state = callbacks.state
    private val commands = Mutex()
    private var shutdown: Shutdown? = null

    override suspend fun start() = withContext(Dispatchers.IO) {
        commands.withLock { shutdown == null && WebNative.start(slot, handle) == 1 }
    }

    // The preview's simulator treats any return as sent. Never connect this API to that queue.
    override suspend fun submit(key: ThreadKey, id: String) = withContext(Dispatchers.IO) {
        commands.withLock {
            if (shutdown != null || key.accountId != accountId || state.value != WebState.Online)
                return@withLock Submission.Rejected
            val message = store.claimWebText(key.chatId, id) ?: return@withLock Submission.Rejected
            when (WebNative.send(slot, handle, key.chatId, message.id, message.text)) {
                1 -> Submission.Submitted
                0 -> {
                    // Only zero guarantees the SDK send never started.
                    store.resolveWebText(key.chatId, message.id, message.text, Delivery.Pending)
                    Submission.Rejected
                }
                else -> Submission.Unknown
            }
        }
    }

    override suspend fun unlink() = close(unlink = true)

    private suspend fun close(unlink: Boolean): Shutdown = withContext(NonCancellable + Dispatchers.IO) {
        commands.withLock {
            shutdown?.let { return@withLock it }
            if (unlink) callbacks.retire()
            val result = WebNative.close(slot, handle, unlink)
            callbacks.retire()
            when (result) {
                1 -> Shutdown.Closed
                2 -> Shutdown.LocalOnly
                else -> Shutdown.Failed
            }.also { shutdown = it }
        }
    }

    companion object {
        // Opening restores local state only. Starting the Web socket is a separate decision.
        suspend fun <T> use(context: Context, slot: Int, action: suspend (WebSession) -> T): T =
            withContext(Dispatchers.IO) {
                require(slot in 0..3)
                val app = context.applicationContext
                // Open does not start the socket. Resolve ownership before exposing a DAO
                // or accepting callbacks. Leave old slot-only files intact for recovery.
                val callbacks = WebCallbacks()
                val handle = WebNative.open(slot, app.noBackupFilesDir.absolutePath, callbacks)
                check(handle > 0)
                var session: WebSession? = null
                var database: AccountDatabase? = null
                try {
                    val owner = checkNotNull(callbacks.owner)
                    val accountId = "web-$slot-$owner"
                    val db = AccountDatabase.open(app, Account(accountId, ""))
                    database = db
                    val store = db.store()
                    check(callbacks.state.value == WebState.Restored || !store.hasAccountData())
                    callbacks.attach(store)
                    val active = WebSession(slot, accountId, handle, store, callbacks)
                    session = active
                    store.expire(SystemClock.now())
                    coroutineScope {
                        val expiry = launch {
                            store.watchExpiry(SystemClock) { store.expire(SystemClock.now()) }
                        }
                        try { action(active) } finally { expiry.cancel() }
                    }
                } finally {
                    try {
                        val active = session
                        if (active == null) {
                            withContext(NonCancellable) {
                                callbacks.retire()
                                check(WebNative.close(slot, handle, false) == 1)
                            }
                        } else check(active.close(unlink = false) != Shutdown.Failed)
                    } finally {
                        database?.close()
                    }
                }
            }
    }
}
