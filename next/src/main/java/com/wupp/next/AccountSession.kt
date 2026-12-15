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

fun interface Clock {
    fun now(): Long
}

object SystemClock : Clock {
    override fun now() = System.currentTimeMillis()
}

object PreviewTransport : Transport {
    override suspend fun send(account: Account, message: Message) { delay(650) }
}

open class AccountWriter(
    val account: Account,
    val store: ChatStore,
    protected val clock: Clock,
    private val alias: suspend (String) -> String? = { null },
) {
    private val writes = Mutex()

    // Keep foreground commands in order within this account. Never hold the lock during delivery.
    suspend fun write(action: suspend ChatStore.() -> Unit) = writes.withLock { store.action() }

    suspend fun openDirect(number: String): ThreadKey {
        require(account.live)
        val phone = requireNotNull(internationalNumber(number))
        val chat = Chat(phone.drop(1) + "@s.whatsapp.net", phone)
        val other = alias(chat.id)
        return ThreadKey(account.id, writes.withLock { store.openDirect(chat, other) })
    }

    suspend fun send(key: ThreadKey, text: String, reply: String?) {
        require(key.accountId == account.id)
        require(text.isNotBlank())
        val body = text.trim()
        if (account.live) require(reply == null && body.encodeToByteArray().size <= 65536)
        write {
            val quote = reply?.let { message(key.chatId, it) }?.takeUnless { it.revoked }
            append(Message(key.chatId, UUID.randomUUID().toString(), clock.now(),
                body, "You", Delivery.Pending, quote?.let { it.author + " · " + it.text },
                quote?.id))
        }
    }
}

internal val Account.live get() = id.startsWith("web-")

private val international = Regex("""\+[1-9][0-9]{6,14}""")
internal fun internationalNumber(input: String) =
    input.trim().replace(" ", "").replace("-", "").takeIf(international::matches)

class AccountSession(
    account: Account,
    store: ChatStore,
    private val transport: Transport,
    clock: Clock = SystemClock,
) : AccountWriter(account, store, clock) {
    init { require(!account.live) }

    val state = combine(store.connection().filterNotNull(), store.summaries(), store.statuses(), store.appearance()) {
        connection, summaries, statuses, appearance ->
        val display = appearance?.let { account.copy(label = it.label, color = it.color) } ?: account
        AccountState(display, connection.online, summaries, statuses)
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

    // A batch from the transport. Runs in the same order as local writes for this account.
    suspend fun receive(events: List<ChatEvent>) = write { receive(events, clock.now()) }

    suspend fun expireDue() = write { expire(clock.now()) }

    suspend fun expireOnTime() = store.watchExpiry(clock, ::expireDue)

}

// Re-arm after each removal and when a batch changes the next deadline.
internal suspend fun ChatStore.watchExpiry(clock: Clock, onDue: suspend () -> Unit) {
    nextExpiry().distinctUntilChanged().collectLatest { at ->
        if (at == null) return@collectLatest
        delay((at - clock.now()).coerceAtLeast(0))
        onDue()
    }
}
