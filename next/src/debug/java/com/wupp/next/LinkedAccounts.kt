package com.wupp.next

import android.app.Application
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

internal enum class LinkPhase {
    Empty, Opening, Pairing, Online, Offline, Stopping, Unlinked, LocalOnly, Blocked, Failed, Unavailable
}

// No credentials in the projection. QR material exists only until the next SDK event or expiry.
internal class LinkStatus(val phase: LinkPhase, val qr: WebState.Pairing? = null)

internal class LinkedAccounts(private val app: Application, private val scope: CoroutineScope) {
    private val slots = List(4) { LinkSlot(app, it, scope) }
    val accounts = combine(slots.map { it.inbox }) { states -> states.filterNotNull() }
    val links = combine(slots.map { it.status }) { it.toList() }
        .stateIn(scope, SharingStarted.Eagerly, slots.map { it.status.value })

    init { slots.forEach { it.open(restoreOnly = true) } }

    fun find(id: String) = slots.firstNotNullOfOrNull { it.writer?.takeIf { w -> w.account.id == id } }
    fun connect(index: Int) = slots[index].open(restoreOnly = false)
    fun cancel(index: Int) = slots[index].stop(unlink = false)
    fun unlink(index: Int) = slots[index].stop(unlink = true)
}

// Slot commands run on the ViewModel's main dispatcher. WebSession owns IO and shutdown.
internal class LinkSlot(
    private val app: Application,
    private val index: Int,
    private val scope: CoroutineScope,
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
            listOf(LinkPhase.Empty, LinkPhase.Failed, LinkPhase.Blocked)) return
        status.value = LinkStatus(LinkPhase.Opening)
        stop = CompletableDeferred()
        job = scope.launch {
            var outcome = LinkPhase.Empty
            try {
                if (restoreOnly && !withContext(Dispatchers.IO) {
                        File(app.noBackupFilesDir, "web-$index/session.db").isFile
                    }) return@launch
                useSession { web ->
                    if (!stop.isCompleted && (!restoreOnly || web.state.value == WebState.Restored)) {
                        outcome = runSession(web)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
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
                    WebState.Online, WebState.Restored, WebState.Offline -> {
                        if (writer == null) {
                            writer = AccountWriter(account, web.store, SystemClock)
                            launch { web.deliverTexts() }
                            launch { observeInbox(web, account) }
                        }
                        status.value = LinkStatus(if (state == WebState.Online) LinkPhase.Online else LinkPhase.Offline)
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
            WebState.StorageFailure, WebState.PairFailed, WebState.Closed -> LinkPhase.Failed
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
        if (submit(ThreadKey(accountId, item.chatId), item.id) == Submission.Rejected) {
            store.finish(item.chatId, item.id, Delivery.Failed)
        }
    }
}
