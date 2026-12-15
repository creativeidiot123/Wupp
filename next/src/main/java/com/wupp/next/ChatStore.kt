package com.wupp.next

import android.content.Context
import androidx.room.*
import androidx.room.migration.AutoMigrationSpec
import kotlinx.coroutines.flow.Flow

data class Account(val id: String, val label: String, val color: Int? = null)

// Each database belongs to one account. A null color uses its default, zero hides the accent.
@Entity
data class AccountAppearance(@PrimaryKey val id: Int = 1, val label: String, val color: Int?)
data class ThreadKey(val accountId: String, val chatId: String)

@Entity
data class Chat(
    @PrimaryKey val id: String,
    val title: String,
    val groupChat: Boolean = false,
    val pinned: Boolean = false,
    val unread: Int = 0,
    val updated: Long = 0,
    val draft: String = "",
    val replyTo: String? = null,
)

// The inbox preview is read from the newest visible message, never stored a second time.
data class ChatSummary(
    @Embedded val chat: Chat,
    val lastAuthor: String?,
    val lastText: String?,
    val latestDelivery: Delivery?,
)

data class InboxRow(val account: Account, val summary: ChatSummary, val online: Boolean) {
    val chat get() = summary.chat
    val key get() = ThreadKey(account.id, chat.id)
}

enum class Delivery { Incoming, Pending, Unconfirmed, Sent, Failed }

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

const val STATUS_LIFETIME = 24 * 60 * 60_000L

// A contact's text status. Ids are unique within one account. Rows go away at expiresAt.
@Entity(indices = [Index("expiresAt"), Index("author", "time")])
data class Status(
    @PrimaryKey val id: String,
    val author: String,
    val text: String,
    val background: Int,
    val time: Long,
    val expiresAt: Long,
    val seen: Boolean = false,
    // Deleted by its author. Kept empty until it expires so a replay can't restore it.
    val revoked: Boolean = false,
)

// What a transport hands over, in batches. A batch commits in one transaction.
sealed interface ChatEvent {
    data class Received(val message: Message, val title: String, val groupChat: Boolean) : ChatEvent
    data class Revoked(val chatId: String, val id: String, val time: Long, val groupChat: Boolean = false) : ChatEvent
    data class StatusPosted(val status: Status) : ChatEvent
    data class StatusRevoked(val id: String, val time: Long) : ChatEvent
}

data class MessageRef(val chatId: String, val id: String)

@Entity
data class Connection(@PrimaryKey val id: Int = 1, val online: Boolean = true)

@Dao
abstract class ChatStore {
    @Query("SELECT * FROM AccountAppearance WHERE id = 1")
    abstract fun appearance(): Flow<AccountAppearance?>

    @Upsert
    abstract suspend fun saveAppearance(value: AccountAppearance)

    @Query("SELECT EXISTS(SELECT 1 FROM Chat) OR EXISTS(SELECT 1 FROM Status) OR EXISTS(SELECT 1 FROM AccountAppearance)")
    abstract suspend fun hasAccountData(): Boolean

    // Ordering is applied once, after merging the account summaries.
    @Query("""
        SELECT Chat.*, m.author AS lastAuthor, m.text AS lastText, m.delivery AS latestDelivery
        FROM Chat LEFT JOIN Message AS m ON m.rowid = (
            SELECT rowid FROM Message WHERE chatId = Chat.id AND NOT revoked
            ORDER BY time DESC, rowid DESC LIMIT 1)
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

    @Query("""
        SELECT MIN(at) FROM (SELECT MIN(expiresAt) AS at FROM Message
                             UNION ALL SELECT MIN(expiresAt) FROM Status)
    """)
    abstract fun nextExpiry(): Flow<Long?>

    @Query("SELECT * FROM Status WHERE NOT revoked ORDER BY time")
    abstract fun statuses(): Flow<List<Status>>

    @Query("UPDATE Status SET seen = 1 WHERE id = :id AND NOT seen")
    abstract suspend fun markStatusSeen(id: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertStatus(status: Status): Long

    @Query("UPDATE Status SET text = '', revoked = 1 WHERE id = :id")
    protected abstract suspend fun clearStatus(id: String): Int

    // A message deleted while still queued is never sent.
    @Query("SELECT * FROM Message WHERE delivery = 'Pending' AND NOT revoked ORDER BY rowid LIMIT 1")
    abstract fun nextPending(): Flow<Message?>

    @Upsert
    abstract suspend fun setConnection(value: Connection)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertChat(chat: Chat)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract suspend fun insertMessage(message: Message): Long

    @Query("UPDATE Chat SET draft = :text, replyTo = :reply WHERE id = :id AND (draft != :text OR replyTo IS NOT :reply)")
    protected abstract suspend fun writeDraft(id: String, text: String, reply: String?)

    // A draft can only reply to a message that still exists and wasn't deleted.
    @Transaction
    open suspend fun saveDraft(id: String, text: String, reply: String?) =
        writeDraft(id, text, reply?.takeIf { message(id, it)?.revoked == false })

    @Query("UPDATE Chat SET unread = 0 WHERE id = :id AND unread > 0")
    abstract suspend fun markRead(id: String)

    @Query("UPDATE Chat SET pinned = NOT pinned WHERE id = :id")
    abstract suspend fun togglePin(id: String)

    @Query("UPDATE Message SET delivery = :result WHERE chatId = :chatId AND id = :id AND delivery = 'Pending'")
    abstract suspend fun finish(chatId: String, id: String, result: Delivery)

    // Reserve the intent before crossing JNI. A crash or uncertain result must not replay it.
    @Transaction
    open suspend fun claimWebText(chatId: String, id: String): Message? {
        val item = message(chatId, id) ?: return null
        if (item.delivery != Delivery.Pending || item.revoked || item.quoteId != null ||
            item.expiresAt != null) return null
        finish(chatId, id, Delivery.Unconfirmed)
        return item
    }

    @Query("""
        UPDATE Message SET delivery = :result WHERE chatId = :chatId AND id = :id
        AND delivery = 'Unconfirmed' AND NOT revoked AND text = :text
    """)
    abstract suspend fun resolveWebText(chatId: String, id: String, text: String, result: Delivery)

    @Query("UPDATE Message SET delivery = 'Pending' WHERE chatId = :chatId AND id = :id AND delivery = 'Failed' AND NOT revoked")
    abstract suspend fun retry(chatId: String, id: String)

    @Query("UPDATE Chat SET updated = MAX(updated, :time), unread = unread + :unread WHERE id = :id")
    protected abstract suspend fun bump(id: String, time: Long, unread: Int)

    // The local preview stores the send intent in the pending message itself.
    @Transaction
    open suspend fun append(message: Message, unread: Boolean = false) {
        if (insertMessage(message) == -1L) return
        bump(message.chatId, message.time, if (unread && !message.mine) 1 else 0)
        if (message.delivery == Delivery.Pending) writeDraft(message.chatId, "", null)
    }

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
    }

    // Deduplicates by (chat, message ID). A late original never replaces a deletion and an
    // already expired message is never stored.
    @Transaction
    open suspend fun receive(events: List<ChatEvent>, now: Long) {
        for (event in events) when (event) {
            is ChatEvent.Received -> {
                val message = event.message
                if (message.expiresAt != null && message.expiresAt <= now) continue
                if (message.delivery == Delivery.Sent) {
                    resolveWebText(message.chatId, message.id, message.text, Delivery.Sent)
                }
                insertChat(Chat(message.chatId, event.title, event.groupChat))
                append(message, unread = true)
            }
            is ChatEvent.Revoked -> {
                if (clear(event.chatId, event.id) == 0) {
                    // A delete can be the first event for a chat. Keep its replay marker.
                    insertChat(Chat(event.chatId, event.chatId, event.groupChat))
                    insertMessage(Message(event.chatId, event.id, event.time, "", "", Delivery.Incoming,
                        revoked = true))
                }
                forget(event.chatId, event.id)
            }
            is ChatEvent.StatusPosted -> if (event.status.expiresAt > now) insertStatus(event.status)
            is ChatEvent.StatusRevoked -> if (clearStatus(event.id) == 0) {
                insertStatus(Status(event.id, "", "", 0, event.time, event.time + STATUS_LIFETIME, revoked = true))
            }
        }
    }

    @Query("SELECT chatId, id FROM Message WHERE expiresAt <= :now")
    protected abstract suspend fun expired(now: Long): List<MessageRef>

    @Query("DELETE FROM Message WHERE expiresAt <= :now")
    protected abstract suspend fun deleteExpired(now: Long)

    @Query("DELETE FROM Status WHERE expiresAt <= :now")
    protected abstract suspend fun deleteExpiredStatuses(now: Long)

    @Transaction
    open suspend fun expire(now: Long) {
        val gone = expired(now)
        deleteExpired(now)
        gone.forEach { forget(it.chatId, it.id) }
        deleteExpiredStatuses(now)
    }

    @Query("SELECT EXISTS(SELECT 1 FROM Connection)")
    protected abstract suspend fun initialized(): Boolean

    @Transaction
    open suspend fun initialize(fixtures: List<Pair<Chat, List<Message>>>, statuses: List<Status> = emptyList()) {
        if (initialized()) return
        setConnection(Connection())
        for ((chat, messages) in fixtures) {
            insertChat(chat)
            messages.forEach { append(it) }
        }
        statuses.forEach { insertStatus(it) }
    }
}

// Version 1 stored a formatted preview on each chat. It is now derived from Message.
@DeleteColumn(tableName = "Chat", columnName = "preview")
class DropStoredPreview : AutoMigrationSpec

@Database(entities = [Chat::class, Message::class, Connection::class, Status::class, AccountAppearance::class],
    version = 3, autoMigrations = [
        AutoMigration(from = 1, to = 2, spec = DropStoredPreview::class),
        AutoMigration(from = 2, to = 3)
    ])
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
