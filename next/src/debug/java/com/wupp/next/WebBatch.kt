package com.wupp.next

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

// Big endian. Version 2 adds an optional verified direct-chat alias and receipt records.
internal fun decodeBatch(bytes: ByteArray): List<ChatEvent>? {
    if (bytes.size !in 8..(1_048_576 + 8)) return null
    val input = ByteBuffer.wrap(bytes)
    val version = input.int
    if (version !in 1..2) return null
    val count = input.int
    if (count !in 1..256) return null
    fun field(): String? {
        if (input.remaining() < 4) return null
        val size = input.int
        if (size !in 0..input.remaining()) return null
        val value = ByteArray(size)
        input.get(value)
        return try {
            value.decodeToString(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            null
        }
    }
    val events = ArrayList<ChatEvent>(count)
    repeat(count) {
        if (input.remaining() < 18) return null
        val kind = input.get().toInt()
        val group = input.get().toInt()
        val time = input.long
        val expiry = input.long
        if (kind !in 0..6 || group !in 0..1) return null
        val chat = field()?.takeIf(String::isNotBlank) ?: return null
        val alias = if (version == 2) (field() ?: return null).ifEmpty { null } else null
        if (alias != null && (group != 0 || !validPair(chat, alias))) return null
        val id = field()?.takeIf(String::isNotBlank) ?: return null
        val sender = field() ?: return null
        val text = field() ?: return null
        if (kind >= 3) {
            if (version != 2 || time != 0L || expiry != 0L || text.isNotEmpty() || sender.isNotEmpty()) return null
            val level = when (kind) {
                3 -> Delivery.Sent
                4 -> Delivery.Delivered
                5 -> Delivery.Read
                else -> Delivery.Failed
            }
            events.add(ChatEvent.Progress(chat, alias, id, level))
            return@repeat
        }
        if (time <= 0 || (expiry != 0L && expiry <= time)) return null
        if (kind == 2) {
            if (text.isNotEmpty()) return null
            events.add(ChatEvent.Revoked(chat, id, time, group == 1, alias))
        } else {
            if (text.isEmpty()) return null
            val delivery = if (kind == 1) Delivery.Sent else Delivery.Incoming
            val message = Message(chat, id, time, text, sender, delivery, expiresAt = expiry.takeIf { it > 0 })
            events.add(ChatEvent.Received(message, chat, group == 1, alias))
        }
    }
    return events.takeUnless { input.hasRemaining() }
}

private val phoneAddress = Regex("""[0-9]+@s\.whatsapp\.net""")
private val lidAddress = Regex("""[0-9]+@lid""")
internal fun validPair(a: String, b: String) =
    (phoneAddress.matches(a) && lidAddress.matches(b)) || (lidAddress.matches(a) && phoneAddress.matches(b))
