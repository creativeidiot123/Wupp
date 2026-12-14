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
    indices = [Index("chatId", "time"), Index("delivery", "time")],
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
) {
    val mine get() = delivery != Delivery.Incoming
}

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

    @Query("SELECT * FROM Message WHERE delivery = 'Pending' ORDER BY rowid LIMIT 1")
    abstract fun nextPending(): Flow<Message?>

    @Upsert
    abstract suspend fun setConnection(value: Connection)

    @Insert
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

    // The local preview stores the send intent in the pending message itself.
    @Transaction
    open suspend fun append(message: Message, unread: Boolean = false) {
        if (insertMessage(message) == -1L) return
        val preview = when {
            message.mine -> "You: " + message.text
            find(message.chatId)?.groupChat == true -> message.author + ": " + message.text
            else -> message.text
        }
        summarize(message.chatId, preview, message.time, if (unread && !message.mine) 1 else 0)
        if (message.delivery == Delivery.Pending) saveDraft(message.chatId, "", null)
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

@Database(entities = [Chat::class, Message::class, Connection::class], version = 1)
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
