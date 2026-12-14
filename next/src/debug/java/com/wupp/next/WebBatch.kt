package com.wupp.next

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

// Big endian v1. Validate the entire frame before handing any records to Room.
internal fun decodeBatch(bytes: ByteArray): List<ChatEvent>? {
    if (bytes.size !in 8..(1_048_576 + 8)) return null
    val input = ByteBuffer.wrap(bytes)
    if (input.int != 1) return null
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
        if (kind !in 0..2 || group !in 0..1 || time <= 0 || (expiry != 0L && expiry <= time)) return null
        val chat = field()?.takeIf(String::isNotBlank) ?: return null
        val id = field()?.takeIf(String::isNotBlank) ?: return null
        val sender = field() ?: return null
        val text = field() ?: return null
        if (kind == 2) {
            if (text.isNotEmpty()) return null
            events.add(ChatEvent.Revoked(chat, id, time, group == 1))
        } else {
            if (text.isEmpty()) return null
            val delivery = if (kind == 1) Delivery.Sent else Delivery.Incoming
            val message = Message(chat, id, time, text, sender, delivery, expiresAt = expiry.takeIf { it > 0 })
            events.add(ChatEvent.Received(message, chat, group == 1))
        }
    }
    return events.takeUnless { input.hasRemaining() }
}
