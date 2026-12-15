package com.wupp.next

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import java.util.UUID

enum class Filter(val label: String) { All("All chats"), Groups("Groups"), People("People"), Unread("Unread") }

data class AccountState(
    val account: Account,
    val online: Boolean,
    val summaries: List<ChatSummary>,
    val statuses: List<Status> = emptyList(),
    val loading: Boolean = false,
) {
    val unread get() = summaries.sumOf { it.chat.unread }
}

// One person's updates in one account. The same person in two accounts stays two threads.
data class StatusThread(val account: Account, val author: String, val items: List<Status>) {
    val key get() = ThreadKey(account.id, author)
    val unseen get() = items.any { !it.seen }
    val latest get() = items.last().time
    // Open at the first unseen update, or replay from the start when all are seen.
    val startIndex get() = items.indexOfFirst { !it.seen }.coerceAtLeast(0)
}

fun statusThreads(states: List<AccountState>): List<StatusThread> =
    states.flatMap { state ->
        state.statuses.groupBy { it.author }.map { (author, items) -> StatusThread(state.account, author, items) }
    }.sortedWith(compareByDescending<StatusThread> { it.unseen }.thenByDescending { it.latest }
        .thenBy { it.account.id }.thenBy { it.author })

fun inbox(states: List<AccountState>, selected: String?): List<InboxRow> =
    states.asSequence().filter { selected == null || it.account.id == selected }
        .flatMap { state -> state.summaries.asSequence().map { InboxRow(state.account, it, state.online) } }
        .sortedWith(compareByDescending<InboxRow> { it.chat.pinned }
            .thenByDescending { it.chat.updated }.thenBy { it.account.id }.thenBy { it.chat.id })
        .toList()

fun filterRows(rows: List<InboxRow>, filter: Filter, query: String): List<InboxRow> {
    val term = query.trim()
    if (filter == Filter.All && term.isEmpty()) return rows
    return rows.filter { row ->
        val chat = row.chat
        val matches = when (filter) {
            Filter.All -> true
            Filter.Unread -> chat.unread > 0
            Filter.Groups -> chat.groupChat
            Filter.People -> !chat.groupChat
        }
        matches && (term.isEmpty() || chat.title.contains(term, true) ||
            row.summary.lastText.orEmpty().contains(term, true) || chat.draft.contains(term, true))
    }
}

class InboxModel(app: Application) : AndroidViewModel(app) {
    private val databases = previewAccounts.associateWith { AccountDatabase.open(app, it) }
    private val sessions = databases.entries.associate { (account, db) ->
        account.id to AccountSession(account, db.store(), PreviewTransport)
    }
    private val _error = MutableStateFlow<String?>(null)
    val error = _error.asStateFlow()
    fun dismissError() { _error.value = null }

    private fun report(account: Account, message: String) {
        val label = accounts.value.firstOrNull { it.account.id == account.id }?.account?.label ?: account.label
        _error.value = label + " · " + message
    }

    // One observer per database. A broken account must not cancel the other inboxes.
    private val now = SystemClock.now()
    val accounts = combine(sessions.values.map { session ->
        session.state.onStart {
            // A slow database must not delay the first emission from the other accounts.
            emit(AccountState(session.account, false, emptyList(), loading = true))
            session.store.initialize(sampleChats(session.account, now), sampleStatuses(session.account, now))
        }.catch {
            report(session.account, "Couldn’t load chats. Reopen the preview to retry.")
            emit(AccountState(session.account, false, emptyList()))
        }
    }) { it.toList() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    // Every account's work runs in its own coroutine, so one failure only reports that account.
    private fun run(session: AccountSession, failure: String, action: suspend AccountSession.() -> Unit) =
        viewModelScope.launch {
            try { session.action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { report(session.account, failure) }
        }

    init {
        sessions.values.forEach { session ->
            run(session, "Delivery stopped. Reopen the preview to retry.") { deliverPending() }
            run(session, "Couldn’t remove expired messages.") { expireOnTime() }
        }
    }

    private fun write(accountId: String, action: suspend ChatStore.() -> Unit) =
        run(sessions.getValue(accountId), "Couldn’t save changes on this device.") { write(action) }

    // Timers pause while the device sleeps, so check again whenever the app returns.
    fun expireDue() = sessions.values.forEach { run(it, "Couldn’t remove expired messages.") { expireDue() } }

    fun history(key: ThreadKey, limit: Int): Flow<List<Message>> {
        val session = sessions.getValue(key.accountId)
        return session.store.history(key.chatId, limit).catch {
            report(session.account, "Couldn’t load messages.")
            emit(emptyList())
        }
    }

    fun markRead(key: ThreadKey) = write(key.accountId) { markRead(key.chatId) }
    // Local only in the preview. The live adapter will send WhatsApp's normal viewed receipt.
    fun seeStatus(account: Account, id: String) = write(account.id) { markStatusSeen(id) }
    fun pin(key: ThreadKey) = write(key.accountId) { togglePin(key.chatId) }
    fun retry(key: ThreadKey, id: String) = write(key.accountId) { retry(key.chatId, id) }
    fun draft(key: ThreadKey, text: String, reply: String?) = write(key.accountId) {
        saveDraft(key.chatId, text, reply)
    }

    fun send(key: ThreadKey, text: String, reply: String?, onResult: (Boolean) -> Unit) {
        val session = sessions.getValue(key.accountId)
        viewModelScope.launch {
            try {
                session.send(key, text, reply)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                report(session.account, "Couldn’t queue your message. Try again.")
                onResult(false)
                return@launch
            }
            onResult(true)
        }
    }

    fun online(account: Account, enabled: Boolean) = write(account.id) {
        setConnection(Connection(online = enabled))
    }

    fun editAccount(id: String, label: String, color: Int?) {
        val name = label.trim()
        if (name.isBlank() || name.length > ACCOUNT_NAME_LIMIT) return
        write(id) { saveAppearance(AccountAppearance(label = name, color = color)) }
    }

    fun simulateIncoming(account: Account) {
        val message = Message("compose", UUID.randomUUID().toString(), SystemClock.now(),
            if (account.id == "work") "The new build is ready to try." else "Shall we meet at the entrance?",
            "Grace Hopper", Delivery.Incoming)
        run(sessions.getValue(account.id), "Couldn’t save changes on this device.") {
            receive(listOf(ChatEvent.Received(message, "Compose Developers", groupChat = true)))
        }
    }

    fun simulateStatus(account: Account) {
        val now = SystemClock.now()
        val status = Status(UUID.randomUUID().toString(), if (account.id == "work") "Linus Torvalds" else "Maya",
            if (account.id == "work") "Release candidate is up for testing." else "Look at this sunset 🌅",
            0xFF1565C0.toInt(), now, now + STATUS_LIFETIME)
        run(sessions.getValue(account.id), "Couldn’t save changes on this device.") {
            receive(listOf(ChatEvent.StatusPosted(status)))
        }
    }

    override fun onCleared() = databases.values.forEach { it.close() }
}
