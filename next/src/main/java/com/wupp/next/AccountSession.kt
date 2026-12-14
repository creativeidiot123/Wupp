package com.wupp.next

import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

fun interface Transport {
    suspend fun send(account: Account, message: Message)
}

object PreviewTransport : Transport {
    override suspend fun send(account: Account, message: Message) { delay(650) }
}

class AccountSession(
    val account: Account,
    val store: ChatStore,
    private val transport: Transport
) {
    private val writes = Mutex()

    // Keep foreground commands in order within this account. Never hold the lock during delivery.
    suspend fun write(action: suspend ChatStore.() -> Unit) = writes.withLock { store.action() }

    val state = combine(store.connection().filterNotNull(), store.summaries()) { connection, summaries ->
        AccountState(account, connection.online, summaries)
    }

    suspend fun deliverPending() {
        // Only a connection change should interrupt a send. Re-read the queue after each
        // result so a retry or insert during delivery can't cancel or replay the current item.
        store.connection().distinctUntilChanged().collectLatest { connection ->
            if (connection?.online != true) return@collectLatest
            while (true) {
                val item = store.nextPending().filterNotNull().first()
                val result = try {
                    transport.send(account, item)
                    Delivery.Sent
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    currentCoroutineContext().ensureActive()
                    Delivery.Failed
                }
                store.finish(item.chatId, item.id, result)
            }
        }
    }

    suspend fun send(key: ThreadKey, text: String, reply: String?) {
        require(key.accountId == account.id)
        require(text.isNotBlank())
        write {
            val quote = reply?.let { message(key.chatId, it) }
            append(Message(key.chatId, UUID.randomUUID().toString(), System.currentTimeMillis(),
                text.trim(), "You", Delivery.Pending, quote?.let { it.author + " · " + it.text }))
        }
    }
}
