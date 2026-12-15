package com.wupp.next

import androidx.room.Room
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LinkSlotTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val databases = mutableListOf<AccountDatabase>()
    private val chat = "123@g.us"

    @After fun close() = databases.forEach { it.close() }

    private inner class Fake(index: Int) : WebConnection {
        override val accountId = "web-$index-" + "a".repeat(64)
        override val store = Room.inMemoryDatabaseBuilder(app, AccountDatabase::class.java).build()
            .also { databases.add(it) }.store()
        val callbacks = WebCallbacks(store).apply { update(0, 0, "a".repeat(64)) }
        override val state = callbacks.state
        var starts = 0
        var sends = 0
        var logouts = 0
        var result = Submission.Unknown
        override suspend fun start(): Boolean { starts++; return true }
        val presence = mutableListOf<Int>()
        override suspend fun network(action: Int): Boolean { presence.add(action); return true }
        override suspend fun alias(chat: String): String? = null
        override suspend fun unlink(): Shutdown { logouts++; return Shutdown.LocalOnly }
        override suspend fun submit(key: ThreadKey, id: String): Submission {
            assertEquals(ThreadKey(accountId, chat), key)
            val item = checkNotNull(store.claimWebText(chat, id))
            sends++
            if (result == Submission.Rejected) store.resolveWebText(chat, id, item.text, Delivery.Pending)
            return result
        }
        suspend fun incoming() {
            store.receive(listOf(ChatEvent.Received(
                Message(chat, "in", 1, "hello", "sender", Delivery.Incoming), "Group", true)), 2)
        }
    }

    @Test fun qrIsReadableAndNeverIncludedInStateDescription() {
        val payload = "sample,public,temporary,code"
        assertFalse(WebState.Pairing(payload, 123).toString().contains(payload))
        assertNull(renderCode(""))
        val bitmap = checkNotNull(renderCode(payload))
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        val src = RGBLuminanceSource(bitmap.width, bitmap.height, pixels)
        assertEquals(payload, QRCodeReader().decode(BinaryBitmap(HybridBinarizer(src))).text)
    }

    @Test fun switchGuardIgnoresStartupOfflineAndRepeatedSignals() {
        val gate = SwitchGate(1000)
        assertFalse(gate.accept(4999, true))
        assertFalse(gate.accept(5000, false))
        assertTrue(gate.accept(5000, true))
        assertFalse(gate.accept(24999, true))
        assertTrue(gate.accept(25000, true))
    }

    @Test fun visibleHostAnnouncesOncePerOnlineConnection() = runBlocking {
        val web = Fake(0)
        val host = WebHost(app, this)
        val activity = org.robolectric.Robolectric.buildActivity(MainActivity::class.java).get()
        val observer = launch { host.observe(web) }
        host.onActivityStarted(activity)
        yield()
        assertTrue(web.presence.isEmpty())
        web.callbacks.update(3, 0, "")
        withTimeout(5000) { while (web.presence.size < 1) delay(10) }
        web.callbacks.update(4, 0, "")
        host.onActivityStopped(activity)
        delay(50)
        host.onActivityStarted(activity)
        web.callbacks.update(3, 0, "")
        withTimeout(5000) { while (web.presence.size < 2) delay(10) }
        observer.cancelAndJoin()
        assertEquals(listOf(1, 1), web.presence)
    }

    @Test fun hidingWhileAvailableIsInFlightStillSendsAway() = runBlocking {
        val web = Fake(0)
        val slow = object : WebConnection by web {
            override suspend fun network(action: Int): Boolean {
                web.network(action)
                if (action == 1) awaitCancellation()
                return true
            }
        }
        val visible = MutableStateFlow(false)
        val follower = launch { slow.followVisibility(visible, awayAfterMs = 0) }
        withTimeout(5000) {
            while (web.presence.size < 1) delay(10)
            visible.value = true
            while (web.presence.size < 2) delay(10)
            visible.value = false
            while (web.presence.size < 3) delay(10)
        }
        follower.cancelAndJoin()
        assertEquals(listOf(0, 1, 0), web.presence)
    }

    @Test fun awayWaitsAndAQuickReturnSendsNothing() = runBlocking {
        val web = Fake(0)
        val visible = MutableStateFlow(true)
        val follower = launch { web.followVisibility(visible, awayAfterMs = 300) }
        withTimeout(5000) { while (web.presence != listOf(1)) delay(10) }
        visible.value = false
        delay(50)
        visible.value = true
        delay(600)
        assertEquals(listOf(1), web.presence)
        visible.value = false
        withTimeout(5000) { while (web.presence != listOf(1, 0)) delay(10) }
        follower.cancelAndJoin()
    }

    @Test fun signedOutSlotIsRemovableAndThenLinksAgain() = runBlocking {
        withTimeout(15000) {
            val web = Fake(2)
            var blocked = true
            var retired = 0
            var allowed = false
            val slot = LinkSlot(app, 2, this, retire = { retired++; allowed }) { block ->
                if (blocked) throw SlotBlocked()
                block(web)
            }
            slot.open(false)
            slot.status.first { it.phase == LinkPhase.Blocked }
            slot.open(false)
            assertEquals(LinkPhase.Blocked, slot.status.value.phase)
            slot.remove()
            slot.status.first { it.phase == LinkPhase.Blocked }
            assertEquals(1, retired)
            allowed = true
            blocked = false
            slot.remove()
            slot.remove()
            slot.status.first { it.phase == LinkPhase.Empty }
            assertEquals(2, retired)
            slot.remove()
            assertEquals(2, retired)
            slot.open(false)
            web.callbacks.update(3, 0, "")
            slot.status.first { it.phase == LinkPhase.Online }
            slot.stop(true)
            slot.status.first { it.phase == LinkPhase.LocalOnly }
        }
        Unit
    }

    @Test fun stoppedRunnerReopensOnceForAnAuthenticatedWait() = runBlocking {
        withTimeout(10000) {
            val first = Fake(0)
            val restored = Fake(0)
            val until = SystemClock.now() + 60000
            var opens = 0
            val slot = LinkSlot(app, 0, this) { block ->
                val web = if (++opens == 1) first else restored
                web.callbacks.update(1, 0, "a".repeat(64))
                block(web)
            }
            slot.open(false)
            slot.inbox.first { it != null }
            first.callbacks.update(9, until, "")
            slot.inbox.first { it != null && restored.starts == 1 }
            restored.callbacks.update(9, until, "")
            slot.status.first { it.phase == LinkPhase.Failed }
            assertEquals(2, opens)
        }
    }

    @Test fun updateRequiredSurvivesLateExitWithoutLoggingOut() = runBlocking {
        withTimeout(10000) {
            val web = Fake(0)
            val slot = LinkSlot(app, 0, this) { it(web) }
            slot.open(false)
            web.callbacks.update(10, 0, "")
            web.callbacks.update(9, Long.MAX_VALUE, "")
            slot.status.first { it.phase == LinkPhase.Outdated }
            assertEquals(0, web.logouts)
            assertNull(slot.writer)
        }
    }

    @Test fun verifiedAliasesAndOutOfOrderReceiptsShareOnlyOneAccount() = runBlocking {
        val first = Fake(0)
        val other = Fake(1)
        val phone = "12025550101@s.whatsapp.net"
        val lid = "456@lid"
        val item = Message(lid, "out", 1, "hello", "me", Delivery.Unconfirmed)
        for (web in listOf(first, other)) {
            web.store.insertChat(Chat(lid, "Test"))
            web.store.append(item)
        }
        val writer = AccountWriter(Account(first.accountId, "A"), first.store, SystemClock) { lid }
        assertEquals(lid, writer.openDirect("+12025550101").chatId)
        fun frame(kind: Int, alias: String = lid): ByteArray {
            val bytes = java.io.ByteArrayOutputStream()
            java.io.DataOutputStream(bytes).use { out ->
                out.writeInt(2)
                out.writeInt(1)
                out.writeByte(kind)
                out.writeByte(0)
                out.writeLong(0)
                out.writeLong(0)
                for (value in listOf(phone, alias, "out", "", "")) {
                    out.writeInt(value.length)
                    out.writeBytes(value)
                }
            }
            return bytes.toByteArray()
        }
        assertFalse(first.callbacks.commit(frame(3, "12@g.us")))
        for ((code, level) in listOf(3 to Delivery.Sent, 4 to Delivery.Delivered, 5 to Delivery.Read,
            4 to Delivery.Read, 3 to Delivery.Read, 6 to Delivery.Read)) {
            assertTrue(first.callbacks.commit(frame(code)))
            assertEquals(level, first.store.message(lid, "out")?.delivery)
        }
        assertEquals(item, other.store.message(lid, "out"))
        first.store.receive(listOf(ChatEvent.Received(item.copy(chatId = phone, id = "in",
            delivery = Delivery.Incoming), "sender", false, lid)), 2)
        assertEquals(lid, first.store.summaries().first().single().chat.id)
        assertNotNull(first.store.message(lid, "in"))
        first.store.receive(listOf(ChatEvent.Revoked(phone, "out", 3, alias = lid)), 3)
        assertTrue(first.store.message(lid, "out")!!.revoked)
        assertTrue(first.callbacks.commit(frame(5)))
        assertTrue(first.store.message(lid, "out")!!.text.isEmpty())
    }

    @Test fun startingDirectChatIsLocalAndIdempotent() = runBlocking {
        val web = Fake(2)
        val owner = AccountWriter(Account(web.accountId, "Test"), web.store, SystemClock)
        for (invalid in listOf("", "00123456789", "+001234567", "+12345", "+1234567890123456", "+1234@g.us")) {
            assertNull(internationalNumber(invalid))
        }
        val key = owner.openDirect("+1 202-555-0101")
        assertEquals(ThreadKey(web.accountId, "12025550101@s.whatsapp.net"), key)
        web.store.saveDraft(key.chatId, "draft", null)
        assertEquals(key, owner.openDirect("+12025550101"))
        assertEquals("draft", web.store.summaries().first().single().chat.draft)
        assertNull(web.store.nextPending().first())
        assertEquals(0, web.sends)
    }

    @Test fun startupOnlyConnectsRestoredIdentities() = runBlocking {
        withTimeout(10000) {
            val marker = java.io.File(app.noBackupFilesDir, "web-3/session.db")
            check(marker.parentFile!!.mkdirs() && marker.createNewFile())
            val web = Fake(3)
            val slot = LinkSlot(app, 3, this) { it(web) }
            slot.open(restoreOnly = true)
            slot.status.first { it.phase == LinkPhase.Empty }
            assertEquals(0, web.starts)
            assertNull(slot.writer)
            web.callbacks.update(1, 0, "a".repeat(64))
            slot.open(restoreOnly = true)
            slot.inbox.first { it?.account?.id == web.accountId }
            assertEquals(1, web.starts)
            slot.stop(false)
            assertNotNull(slot.writer)
            slot.stop(true)
            slot.status.first { it.phase == LinkPhase.LocalOnly }
        }
        Unit
    }

    @Test fun temporaryLimitKeepsInboxAndRunnerExitDoesNotHang() = runBlocking {
        withTimeout(10000) {
            val web = Fake(1)
            val slot = LinkSlot(app, 1, this) { it(web) }
            web.callbacks.update(3, 0, "")
            slot.open(false)
            slot.inbox.first { it?.online == true }
            web.callbacks.update(5, SystemClock.now() + 60000, "")
            slot.inbox.first { it?.online == false }
            assertNotNull(slot.writer)
            web.callbacks.update(3, 0, "")
            slot.inbox.first { it?.online == true }
            web.callbacks.update(9, 0, "")
            slot.status.first { it.phase == LinkPhase.Failed }
            assertNull(slot.writer)
        }
        Unit
    }

    @Test fun cancelledPairingAndExpiredCodesNeverPublishAnInbox() = runBlocking {
        withTimeout(10000) {
            val web = Fake(0)
            val slot = LinkSlot(app, 0, this) { it(web) }
            slot.open(false)
            slot.open(false)
            yield()
            web.callbacks.update(2, 100, "test")
            slot.status.first { it.phase == LinkPhase.Pairing }
            slot.stop(false)
            slot.status.first { it.phase == LinkPhase.Empty }
            assertNull(slot.status.value.qr)
            assertNull(slot.inbox.value)
            assertEquals(1, web.starts)
            assertEquals(0, web.logouts)
            slot.open(false)
            slot.status.first { it.phase == LinkPhase.Pairing }
            web.callbacks.update(8, 0, "")
            web.callbacks.update(3, 0, "")
            slot.status.first { it.phase == LinkPhase.Failed }
            assertNull(slot.writer)
        }
    }

    @Test fun pairedReconnectAndOfflineQueueRemainScopedAcrossUnlink() = runBlocking {
        withTimeout(15000) {
            val a = Fake(0)
            val b = Fake(1)
            val first = LinkSlot(app, 0, this) { it(a) }
            val second = LinkSlot(app, 1, this) { it(b) }
            first.open(false)
            second.open(false)
            a.callbacks.update(2, 100, "test")
            first.status.first { it.phase == LinkPhase.Pairing }
            assertNull(first.writer)
            a.callbacks.update(7, 0, "")
            a.callbacks.update(4, 0, "")
            b.callbacks.update(3, 0, "")
            a.incoming()
            b.incoming()
            first.inbox.first { it?.summaries?.size == 1 && !it.online }
            second.inbox.first { it?.summaries?.size == 1 && it.online }
            val owner = checkNotNull(first.writer)
            assertThrows(IllegalArgumentException::class.java) {
                AccountSession(owner.account, a.store, PreviewTransport)
            }
            val key = ThreadKey(a.accountId, chat)
            for ((target, body, quote) in listOf(
                Triple(key.copy(accountId = b.accountId), "wrong", null),
                Triple(key, "reply", "in"), Triple(key, "é".repeat(32769), null)
            )) {
                try { owner.send(target, body, quote); fail("Invalid send queued") }
                catch (_: IllegalArgumentException) { }
            }
            owner.send(key, "offline", null)
            val pending = checkNotNull(a.store.nextPending().first())
            assertEquals(0, a.sends)
            a.callbacks.update(3, 0, "")
            a.store.history(chat, 10).first { rows -> rows.any { it.delivery == Delivery.Unconfirmed } }
            a.callbacks.update(4, 0, "")
            first.status.first { it.phase == LinkPhase.Offline }
            a.callbacks.update(3, 0, "")
            first.status.first { it.phase == LinkPhase.Online }
            a.result = Submission.Rejected
            owner.send(key, "second", null)
            a.store.history(chat, 10).first { rows -> rows.any { it.delivery == Delivery.Failed } }
            assertEquals(2, a.sends)
            assertEquals(Delivery.Unconfirmed, a.store.message(chat, pending.id)?.delivery)
            assertEquals(0, b.sends)
            first.stop(true)
            first.stop(true)
            first.status.first { it.phase == LinkPhase.LocalOnly }
            assertEquals(1, a.logouts)
            assertNull(first.inbox.value)
            assertNotNull(second.writer)
            b.callbacks.update(5, Long.MAX_VALUE, "")
            b.callbacks.update(3, 0, "")
            second.status.first { it.phase == LinkPhase.Blocked }
            assertNull(second.inbox.value)
        }
        Unit
    }
}
