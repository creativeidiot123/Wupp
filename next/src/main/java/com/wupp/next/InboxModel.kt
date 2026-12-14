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
    val summaries: List<ChatSummary>
) {
    val unread get() = summaries.sumOf { it.chat.unread }
}

fun inbox(states: List<AccountState>, selected: String?): List<InboxRow> =
    states.asSequence().filter { selected == null || it.account.id == selected }
        .flatMap { state -> state.summaries.asSequence().map { summary ->
            InboxRow(state.account, summary.chat, state.online, summary.latestDelivery)
        } }
        .sortedWith(compareByDescending<InboxRow> { it.chat.pinned }
            .thenByDescending { it.chat.updated }.thenBy { it.account.id }.thenBy { it.chat.id })
        .toList()

fun filterRows(rows: List<InboxRow>, filter: Filter, query: String): List<InboxRow> {
    val term = query.trim()
    if (filter == Filter.All && term.isEmpty()) return rows
    return rows.filter { (_, chat) ->
        val matches = when (filter) {
            Filter.All -> true
            Filter.Unread -> chat.unread > 0
            Filter.Groups -> chat.groupChat
            Filter.People -> !chat.groupChat
        }
        matches && (term.isEmpty() || chat.title.contains(term, true) ||
            chat.preview.contains(term, true) || chat.draft.contains(term, true))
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
        _error.value = account.label + " · " + message
    }

    // One observer per database. A broken account must not cancel the other inboxes.
    private val now = SystemClock.now()
    val accounts = combine(sessions.values.map { session ->
        session.state.onStart {
            session.store.initialize(sampleChats(session.account, now))
        }.catch {
            report(session.account, "Couldn’t load chats. Reopen the preview to retry.")
            emit(AccountState(session.account, false, emptyList()))
        }
    }) { it.toList() }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        sessions.values.forEach { session ->
            viewModelScope.launch {
                try { session.deliverPending() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { report(session.account, "Delivery stopped. Reopen the preview to retry.") }
            }
            viewModelScope.launch {
                try { session.expireOnTime() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { report(session.account, "Couldn’t remove expired messages.") }
            }
        }
    }

    private fun write(accountId: String, action: suspend ChatStore.() -> Unit) {
        val session = sessions.getValue(accountId)
        viewModelScope.launch {
            try { session.write(action) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { report(session.account, "Couldn’t save changes on this device.") }
        }
    }

    fun history(key: ThreadKey, limit: Int): Flow<List<Message>> {
        val session = sessions.getValue(key.accountId)
        return session.store.history(key.chatId, limit).catch {
            report(session.account, "Couldn’t load messages.")
            emit(emptyList())
        }
    }

    fun markRead(key: ThreadKey) = write(key.accountId) { markRead(key.chatId) }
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

    fun simulateIncoming(account: Account) {
        val session = sessions.getValue(account.id)
        val message = Message("compose", UUID.randomUUID().toString(), SystemClock.now(),
            if (account.id == "work") "The new build is ready to try." else "Shall we meet at the entrance?",
            "Grace Hopper", Delivery.Incoming)
        viewModelScope.launch {
            try { session.receive(listOf(ChatEvent.Received(message, "Compose Developers", groupChat = true))) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { report(account, "Couldn’t save changes on this device.") }
        }
    }

    override fun onCleared() = databases.values.forEach { it.close() }
}
