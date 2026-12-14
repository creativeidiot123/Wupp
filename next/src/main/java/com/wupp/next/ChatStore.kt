package com.wupp.next

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

data class Account(val id: String, val label: String)
data class ThreadKey(val accountId: String, val chatId: String)

@Entity
data class Chat(
    @PrimaryKey val id: String,
    val title: String,
    val groupChat: Boolean = false,
    val pinned: Boolean = false,
    val unread: Int = 0,
    val preview: String = "",
    val updated: Long = 0,
    val draft: String = "",
    val replyTo: String? = null,
)

data class ChatSummary(@Embedded val chat: Chat, val latestDelivery: Delivery?)

data class InboxRow(val account: Account, val chat: Chat, val online: Boolean, val delivery: Delivery?) {
    val key get() = ThreadKey(account.id, chat.id)
}

enum class Delivery { Incoming, Pending, Sent, Failed }

@Entity(
    primaryKeys = ["chatId", "id"],
    indices = [Index("chatId", "time"), Index("delivery", "time"), Index("expiresAt"),
        Index("chatId", "quoteId")],
    foreignKeys = [ForeignKey(entity = Chat::class, parentColumns = ["id"], childColumns = ["chatId"])]
)
data class Message(
    val chatId: String,
    val id: String,
    val time: Long,
    val text: String,
    val author: String,
    val delivery: Delivery,
    val quote: String? = null,
    val quoteId: String? = null,
    // Absolute time from the sender. The row is removed once the clock passes it.
    val expiresAt: Long? = null,
    // Deleted for everyone. The row stays with no content so a replay can't restore it.
    @ColumnInfo(defaultValue = "0") val revoked: Boolean = false,
) {
    val mine get() = delivery != Delivery.Incoming
}

// What a transport hands over, in batches. A batch commits in one transaction.
sealed interface ChatEvent {
    data class Received(val message: Message, val title: String, val groupChat: Boolean) : ChatEvent
    data class Revoked(val chatId: String, val id: String, val time: Long) : ChatEvent
}

data class MessageRef(val chatId: String, val id: String)

@Entity
data class Connection(@PrimaryKey val id: Int = 1, val online: Boolean = true)

@Dao
abstract class ChatStore {
    // Ordering is applied once, after merging the account summaries.
    @Query("""
        SELECT Chat.*, (SELECT delivery FROM Message WHERE chatId = Chat.id
                        ORDER BY time DESC, rowid DESC LIMIT 1) AS latestDelivery
        FROM Chat
    """)
    abstract fun summaries(): Flow<List<ChatSummary>>

    @Query("SELECT * FROM Chat WHERE id = :id")
    abstract suspend fun find(id: String): Chat?

    @Query("SELECT * FROM Message WHERE chatId = :chatId ORDER BY time DESC, rowid DESC LIMIT :limit")
    abstract fun history(chatId: String, limit: Int): Flow<List<Message>>

    @Query("SELECT * FROM Message WHERE chatId = :chatId AND id = :id")
    abstract suspend fun message(chatId: String, id: String): Message?

    @Query("SELECT * FROM Connection WHERE id = 1")
    abstract fun connection(): Flow<Connection?>

    @Query("SELECT MIN(expiresAt) FROM Message")
    abstract fun nextExpiry(): Flow<Long?>

    @Query("SELECT * FROM Message WHERE delivery = 'Pending' ORDER BY rowid LIMIT 1")
    abstract fun nextPending(): Flow<Message?>

    @Upsert
    abstract suspend fun setConnection(value: Connection)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertChat(chat: Chat)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertMessage(message: Message): Long

    @Query("UPDATE Chat SET draft = :text, replyTo = :reply WHERE id = :id AND (draft != :text OR replyTo IS NOT :reply)")
    abstract suspend fun saveDraft(id: String, text: String, reply: String?)

    @Query("UPDATE Chat SET unread = 0 WHERE id = :id AND unread > 0")
    abstract suspend fun markRead(id: String)

    @Query("UPDATE Chat SET pinned = NOT pinned WHERE id = :id")
    abstract suspend fun togglePin(id: String)

    @Query("UPDATE Message SET delivery = :result WHERE chatId = :chatId AND id = :id AND delivery = 'Pending'")
    abstract suspend fun finish(chatId: String, id: String, result: Delivery)

    @Query("UPDATE Message SET delivery = 'Pending' WHERE chatId = :chatId AND id = :id AND delivery = 'Failed'")
    abstract suspend fun retry(chatId: String, id: String)

    @Query("""
        UPDATE Chat SET
            preview = CASE WHEN updated <= :time THEN :text ELSE preview END,
            updated = MAX(updated, :time), unread = unread + :increment
        WHERE id = :id
    """)
    protected abstract suspend fun summarize(id: String, text: String, time: Long, increment: Int)

    private suspend fun previewOf(message: Message) = when {
        message.mine -> "You: " + message.text
        find(message.chatId)?.groupChat == true -> message.author + ": " + message.text
        else -> message.text
    }

    // The local preview stores the send intent in the pending message itself.
    @Transaction
    open suspend fun append(message: Message, unread: Boolean = false) {
        if (insertMessage(message) == -1L) return
        summarize(message.chatId, previewOf(message), message.time, if (unread && !message.mine) 1 else 0)
        if (message.delivery == Delivery.Pending) saveDraft(message.chatId, "", null)
    }

    @Query("SELECT * FROM Message WHERE chatId = :chatId AND NOT revoked ORDER BY time DESC, rowid DESC LIMIT 1")
    protected abstract suspend fun latestVisible(chatId: String): Message?

    @Query("UPDATE Chat SET preview = :preview WHERE id = :id")
    protected abstract suspend fun setPreview(id: String, preview: String)

    // Never leave removed text in the inbox row.
    private suspend fun refreshPreview(chatId: String) =
        setPreview(chatId, latestVisible(chatId)?.let { previewOf(it) } ?: "")

    @Query("UPDATE Message SET quote = NULL, quoteId = NULL WHERE chatId = :chatId AND quoteId = :id")
    protected abstract suspend fun dropQuotes(chatId: String, id: String)

    @Query("UPDATE Chat SET replyTo = NULL WHERE id = :chatId AND replyTo = :id")
    protected abstract suspend fun dropDraftReply(chatId: String, id: String)

    @Query("""
        UPDATE Message SET text = '', quote = NULL, quoteId = NULL, expiresAt = NULL, revoked = 1
        WHERE chatId = :chatId AND id = :id
    """)
    protected abstract suspend fun clear(chatId: String, id: String): Int

    private suspend fun forget(chatId: String, id: String) {
        dropQuotes(chatId, id)
        dropDraftReply(chatId, id)
        refreshPreview(chatId)
    }

    // Deduplicates by (chat, message ID). A late original never replaces a deletion and an
    // already expired message is never stored.
    @Transaction
    open suspend fun receive(events: List<ChatEvent>, now: Long) {
        for (event in events) when (event) {
            is ChatEvent.Received -> {
                val message = event.message
                if (message.expiresAt != null && message.expiresAt <= now) continue
                insertChat(Chat(message.chatId, event.title, event.groupChat))
                append(message, unread = true)
            }
            is ChatEvent.Revoked -> {
                if (clear(event.chatId, event.id) == 0) {
                    if (find(event.chatId) == null) continue
                    insertMessage(Message(event.chatId, event.id, event.time, "", "", Delivery.Incoming,
                        revoked = true))
                }
                forget(event.chatId, event.id)
            }
        }
    }

    @Query("SELECT chatId, id FROM Message WHERE expiresAt <= :now")
    protected abstract suspend fun expired(now: Long): List<MessageRef>

    @Query("DELETE FROM Message WHERE expiresAt <= :now")
    protected abstract suspend fun deleteExpired(now: Long)

    @Transaction
    open suspend fun expire(now: Long) {
        val gone = expired(now)
        if (gone.isEmpty()) return
        deleteExpired(now)
        gone.forEach { forget(it.chatId, it.id) }
    }

    @Query("SELECT EXISTS(SELECT 1 FROM Connection)")
    protected abstract suspend fun initialized(): Boolean

    @Transaction
    open suspend fun initialize(fixtures: List<Pair<Chat, List<Message>>>) {
        if (initialized()) return
        setConnection(Connection())
        for ((chat, messages) in fixtures) {
            insertChat(chat)
            messages.forEach { append(it) }
        }
    }
}

@Database(entities = [Chat::class, Message::class, Connection::class], version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)])
abstract class AccountDatabase : RoomDatabase() {
    abstract fun store(): ChatStore

    companion object {
        fun open(context: Context, account: Account): AccountDatabase {
            require(account.id.matches(Regex("[a-z0-9-]+")))
            return Room.databaseBuilder(context.applicationContext, AccountDatabase::class.java,
                "preview-${account.id}.db").build()
        }
    }
}
