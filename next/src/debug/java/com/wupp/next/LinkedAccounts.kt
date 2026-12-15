package com.wupp.next

import android.app.Application
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class LinkPhase {
    Empty, Opening, Pairing, Online, Offline, Cooling, Outdated, Stopping, Unlinked, LocalOnly, Blocked, Failed, Unavailable
}

// No credentials in the projection. QR material exists only until the next SDK event or expiry.
internal class LinkStatus(val phase: LinkPhase, val qr: WebState.Pairing? = null)

internal class LinkedAccounts(app: Application, scope: CoroutineScope, val host: WebHost) {
    private val slots = List(4) { LinkSlot(app, it, scope, host) }
    val accounts = combine(slots.map { it.inbox }) { states -> states.filterNotNull() }
    val links = combine(slots.map { it.status }) { it.toList() }
        .stateIn(scope, SharingStarted.Eagerly, slots.map { it.status.value })

    init {
        host.watch(accounts)
        slots.forEach { it.open(restoreOnly = true) }
    }

    fun find(id: String) = slots.firstNotNullOfOrNull { it.writer?.takeIf { w -> w.account.id == id } }
    fun connect(index: Int) = slots[index].open(restoreOnly = false)
    fun cancel(index: Int) = slots[index].stop(unlink = false)
    fun unlink(index: Int) = slots[index].stop(unlink = true)
    fun remove(index: Int) = slots[index].remove()
}

// The application runs slot commands on Main. WebSession owns IO and shutdown.
internal class LinkSlot(
    private val app: Application,
    private val index: Int,
    private val scope: CoroutineScope,
    private val host: WebHost? = null,
    private val retire: suspend () -> Boolean = {
        withContext(Dispatchers.IO) { WebNative.retire(index, app.noBackupFilesDir.absolutePath) == 1 }
    },
    private val useSession: suspend (suspend (WebConnection) -> Unit) -> Unit = { block ->
        WebSession.use(app, index) { web -> withContext(Dispatchers.Main.immediate) { block(web) } }
    },
) {
    val status = MutableStateFlow(LinkStatus(LinkPhase.Empty))
    val inbox = MutableStateFlow<AccountState?>(null)
    var writer: AccountWriter? = null
        private set
    private var job: Job? = null
    private var stop = CompletableDeferred<Boolean>()

    fun open(restoreOnly: Boolean) {
        if (job?.isCompleted == false || status.value.phase !in
            listOf(LinkPhase.Empty, LinkPhase.Failed, LinkPhase.Unlinked, LinkPhase.LocalOnly)) return
        status.value = LinkStatus(LinkPhase.Opening)
        stop = CompletableDeferred()
        job = scope.launch {
            var outcome = LinkPhase.Empty
            try {
                if (restoreOnly && !withContext(Dispatchers.IO) {
                        File(app.noBackupFilesDir, "web-$index/session.db").isFile
                    }) return@launch
                // If the SDK ended the driver for a timed restriction, hand back to its
                // admission gate exactly once. Never start a new pairing on recovery.
                var resume = false
                do {
                    var endedDuringWait = false
                    useSession { web ->
                        if (!stop.isCompleted && (!(restoreOnly || resume) || web.state.value == WebState.Restored)) {
                            outcome = runSession(web)
                            val exit = web.state.value as? WebState.Exited
                            endedDuringWait = exit != null && exit.until > SystemClock.now() &&
                                exit.until != Long.MAX_VALUE
                        }
                    }
                    if (resume || !endedDuringWait) break
                    resume = true
                    stop = CompletableDeferred()
                } while (true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: SlotBlocked) {
                outcome = LinkPhase.Blocked
            } catch (_: LinkageError) {
                outcome = LinkPhase.Unavailable
            } catch (_: Exception) {
                outcome = LinkPhase.Failed
            } finally {
                detach()
                status.value = LinkStatus(outcome)
            }
        }
    }

    private suspend fun runSession(web: WebConnection): LinkPhase = coroutineScope {
        check(web.start())
        val account = Account(web.accountId, app.getString(R.string.link_account, index + 1))
        val observer = launch {
            web.state.collect { state ->
                if (stop.isCompleted) return@collect
                when (state) {
                    WebState.Fresh, WebState.Waiting -> status.value = LinkStatus(LinkPhase.Opening)
                    is WebState.Pairing -> status.value = LinkStatus(LinkPhase.Pairing, state)
                    WebState.Online, WebState.Restored, WebState.Offline, is WebState.Cooling -> {
                        if (state is WebState.Cooling && !state.paired) {
                            status.value = LinkStatus(LinkPhase.Cooling)
                            return@collect
                        }
                        if (writer == null) {
                            writer = AccountWriter(account, web.store, SystemClock, web::alias)
                            launch { web.deliverTexts() }
                            launch { observeInbox(web, account) }
                            host?.let { launch { it.observe(web) } }
                        }
                        status.value = LinkStatus(when (state) {
                            WebState.Online -> LinkPhase.Online
                            is WebState.Cooling -> LinkPhase.Cooling
                            else -> LinkPhase.Offline
                        })
                    }
                    else -> stop.complete(false)
                }
            }
        }
        val unlink = stop.await()
        detach()
        observer.cancelAndJoin()
        if (!unlink) return@coroutineScope when (web.state.value) {
            is WebState.Restricted -> LinkPhase.Blocked
            WebState.Outdated -> LinkPhase.Outdated
            WebState.StorageFailure, WebState.PairFailed, WebState.Closed, is WebState.Exited -> LinkPhase.Failed
            else -> LinkPhase.Empty
        }
        when (web.unlink()) {
            Shutdown.Closed -> LinkPhase.Unlinked
            Shutdown.LocalOnly -> LinkPhase.LocalOnly
            Shutdown.Failed -> LinkPhase.Failed
        }
    }

    private suspend fun observeInbox(web: WebConnection, account: Account) {
        combine(web.store.summaries(), web.store.appearance(), web.state) { rows, look, state ->
            val display = look?.let { account.copy(label = it.label, color = it.color) } ?: account
            AccountState(display, state == WebState.Online, rows)
        }.collect { if (!stop.isCompleted) inbox.value = it }
    }

    private fun detach() {
        writer = null
        inbox.value = null
    }

    // A logged-out store can't be unlinked or reopened. Retiring it lets this slot link again.
    fun remove() {
        if (job?.isCompleted == false || status.value.phase != LinkPhase.Blocked) return
        status.value = LinkStatus(LinkPhase.Stopping)
        job = scope.launch {
            var removed = false
            try {
                removed = retire()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: LinkageError) {
            } catch (_: Exception) {
            } finally {
                status.value = LinkStatus(if (removed) LinkPhase.Empty else LinkPhase.Blocked)
            }
        }
    }

    fun stop(unlink: Boolean) {
        if (job?.isActive != true || stop.isCompleted || unlink != (writer != null)) return
        status.value = LinkStatus(LinkPhase.Stopping)
        detach()
        stop.complete(unlink)
    }
}

// One FIFO consumer per authenticated identity. Only a proven pre-dispatch failure can be retried.
internal suspend fun WebConnection.deliverTexts() {
    while (currentCoroutineContext().isActive) {
        state.first { it == WebState.Online }
        val item = store.nextPending().filterNotNull().first()
        if (state.value != WebState.Online) continue
        if (submit(ThreadKey(accountId, item.chatId), item.id) == Submission.Rejected &&
            state.value == WebState.Online) {
            store.finish(item.chatId, item.id, Delivery.Failed)
        }
    }
}
