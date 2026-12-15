package com.wupp.next

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class WebSessionTest {
    private val app get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun freshDeviceCannotClaimPreviousSlotOutbox() = runBlocking {
        val root = File.createTempFile("outbox", ".tmp", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext() = this
            override fun getNoBackupFilesDir() = root
            override fun getDatabasePath(name: String) = File(root, name)
        }
        val old = Account("web-0", "")
        val item = Message("123@g.us", "x", 1000, "old owner", "You", Delivery.Pending)
        try {
            val previous = AccountDatabase.open(context, old)
            try {
                previous.store().initialize(listOf(Chat(item.chatId, "Chat") to listOf(item)))
            } finally { previous.close() }
            WebSession.use(context, 0) { session ->
                assertSame(WebState.Fresh, session.state.value)
                assertNull(session.store.claimWebText(item.chatId, item.id))
                assertNull(session.store.find(item.chatId))
            }
            val untouched = AccountDatabase.open(context, old)
            try {
                assertEquals(item, untouched.store().message(item.chatId, item.id))
            } finally { untouched.close() }
        } finally { root.deleteRecursively() }
    }

    @Test
    fun cancellationReleasesTheSlotWithoutStartingTheSocket() = runBlocking {
        val root = File.createTempFile("cancel", ".tmp", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val context = object : ContextWrapper(app) {
            override fun getApplicationContext() = this
            override fun getNoBackupFilesDir() = root
            override fun getDatabasePath(name: String) = File(root, name)
        }
        try {
            try {
                WebSession.use(context, 0) { session ->
                    assertEquals(Submission.Rejected, session.submit(ThreadKey("web-1", "123@g.us"), "x"))
                    throw CancellationException()
                }
            } catch (_: CancellationException) {
                // Reopen immediately. A leaked native handle would reject this open.
            }
            WebSession.use(context, 0) { session ->
                assertSame(WebState.Fresh, session.state.value)
                val chat = Chat("123@g.us", "Group", true)
                val item = Message(chat.id, "x", 1000, "offline", "", Delivery.Pending)
                session.store.initialize(listOf(chat to listOf(item)))
                assertEquals(Submission.Rejected, session.submit(ThreadKey("web-0", "123@g.us"), "x"))
                assertEquals(Delivery.Pending, session.store.message(chat.id, item.id)!!.delivery)
                assertEquals(Shutdown.LocalOnly, session.unlink())
                assertSame(WebState.Closed, session.state.value)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test
    fun twoThenFourClientsAndStaleHandles() = runBlocking {
        // Use a private test directory. Never open an installed preview account.
        val root = File.createTempFile("offline", ".tmp", app.cacheDir).apply {
            check(delete() && mkdir())
        }
        val databases = List(4) { Room.inMemoryDatabaseBuilder(app, AccountDatabase::class.java).build() }
        val callbacks = databases.map { WebCallbacks(it.store()) }
        val handles = LongArray(4)
        fun open(i: Int) = WebNative.open(i, root.absolutePath, callbacks[i])
        try {
            for (i in handles.indices) {
                handles[i] = open(i)
                assertTrue(handles[i] > 0)
                assertSame(WebState.Fresh, callbacks[i].state.value)
                assertTrue(File(root, "web-$i/session.db").isFile)
            }
            assertEquals(4, handles.toSet().size)
            assertEquals(4, callbacks.mapNotNull { it.owner }.toSet().size)
            assertEquals(0L, open(0))
            assertEquals(0, WebNative.close(0, handles[1], true))
            assertEquals(0, WebNative.network(0, handles[1], 2))
            assertNull(WebNative.alias(0, handles[1], "12025550101@s.whatsapp.net"))
            assertEquals(0, WebNative.network(1, handles[1], 1))
            assertEquals(0, WebNative.send(1, handles[1], "123@g.us", "x", "offline"))
            assertEquals(2, WebNative.close(0, handles[0], true))
            val retired = callbacks[0].owner
            val replacement = WebCallbacks()
            handles[0] = WebNative.open(0, root.absolutePath, replacement)
            assertTrue(handles[0] > 0)
            assertNotEquals(retired, replacement.owner)
            assertSame(WebState.Fresh, replacement.state.value)
            val old = handles[1]
            assertEquals(1, WebNative.close(1, old, false))
            handles[1] = 0
            assertEquals(0, WebNative.retire(1, root.absolutePath))
            File(root, "web-1/blocked").writeText(Long.MAX_VALUE.toString())
            assertEquals(-1L, open(1))
            assertEquals(1, WebNative.retire(1, root.absolutePath))
            assertEquals(0, WebNative.retire(1, root.absolutePath))
            handles[1] = open(1)
            assertTrue(handles[1] > 0 && handles[1] != old)
            assertEquals(0, WebNative.close(1, old, true))
            // A persisted wait keeps the real driver offline until shutdown.
            assertEquals(1, WebNative.close(2, handles[2], false))
            File(root, "web-2/blocked").writeText((SystemClock.now() + 600000).toString())
            handles[2] = open(2)
            assertEquals(1, WebNative.start(2, handles[2]))
            assertTrue(callbacks[2].state.value is WebState.Cooling)
        } finally {
            handles.forEachIndexed { index, handle ->
                if (handle > 0) assertEquals(1, WebNative.close(index, handle, false))
            }
            databases.forEach { it.close() }
            root.deleteRecursively()
        }
        Unit
    }

    private fun batch(text: String): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { out ->
            out.writeInt(1)
            out.writeInt(2)
            repeat(2) {
                out.writeByte(0)
                out.writeByte(1)
                out.writeLong(1000)
                out.writeLong(0)
                for (field in listOf("123@g.us", "x", "456@s.whatsapp.net", text)) {
                    val value = field.encodeToByteArray()
                    out.writeInt(value.size)
                    out.write(value)
                }
            }
        }
        return bytes.toByteArray()
    }

    @Test
    fun commitIsAtomicAndAccountScoped() = runBlocking {
        val a = Room.inMemoryDatabaseBuilder(app, AccountDatabase::class.java).build()
        val b = Room.inMemoryDatabaseBuilder(app, AccountDatabase::class.java).build()
        try {
            val first = WebCallbacks(a.store())
            val second = WebCallbacks(b.store())
            val frame = batch("hello 👋")
            assertFalse(first.commit(frame.copyOf(frame.size - 1)))
            assertNull(a.store().find("123@g.us"))
            assertTrue(first.commit(frame))
            assertTrue(first.commit(frame))
            assertEquals(1, a.store().find("123@g.us")!!.unread)
            first.retire()
            assertFalse(first.commit(batch("late")))
            first.update(3, 0, "")
            assertSame(WebState.Closed, first.state.value)
            assertTrue(second.commit(batch("work")))
            assertEquals("hello 👋", a.store().message("123@g.us", "x")!!.text)
            assertEquals("work", b.store().message("123@g.us", "x")!!.text)
        } finally {
            a.close()
            b.close()
        }
    }
}
