package com.mosaabai.fleetcommander.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.charset.StandardCharsets

/**
 * Versioned, bounded binary representation of the conversation.
 * It is an internal payload format; portable backups wrap it in authenticated encryption.
 */
object ConversationArchiveCodec {
    private val magic = byteArrayOf(0x46, 0x43, 0x4D, 0x53) // FCMS
    const val VERSION = 1
    const val MAX_ARCHIVE_BYTES = 8 * 1024 * 1024
    private const val MAX_ID_BYTES = 36
    private const val MAX_TEXT_BYTES = ChatMessageRules.MAX_TEXT_BYTES

    fun encode(messages: List<ChatMessage>): ByteArray {
        require(messages.size <= ChatMessageRules.MAX_MESSAGES) { "Too many messages" }
        val seen = HashSet<String>(messages.size)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.write(magic)
            data.writeByte(VERSION)
            data.writeInt(messages.size)
            messages.forEach { message ->
                ChatMessageRules.validate(message)
                require(seen.add(message.id)) { "Duplicate message ID" }
                writeString(data, message.id, MAX_ID_BYTES)
                data.writeLong(message.createdAtEpochMillis)
                data.writeBoolean(message.fromCaptain)
                writeString(data, message.text, MAX_TEXT_BYTES)
            }
        }
        val encoded = output.toByteArray()
        require(encoded.size <= MAX_ARCHIVE_BYTES) { "Conversation archive exceeds the size limit" }
        return encoded
    }

    fun decode(encoded: ByteArray): List<ChatMessage> {
        if (encoded.isEmpty() || encoded.size > MAX_ARCHIVE_BYTES) {
            throw IllegalArgumentException("Invalid conversation archive size")
        }
        try {
            DataInputStream(ByteArrayInputStream(encoded)).use { data ->
                val foundMagic = ByteArray(magic.size)
                data.readFully(foundMagic)
                if (!foundMagic.contentEquals(magic)) throw IllegalArgumentException("Invalid archive header")
                val version = data.readUnsignedByte()
                if (version != VERSION) throw IllegalArgumentException("Unsupported conversation archive version")
                val count = data.readInt()
                if (count < 0 || count > ChatMessageRules.MAX_MESSAGES) {
                    throw IllegalArgumentException("Invalid message count")
                }
                val seen = HashSet<String>(count)
                val messages = ArrayList<ChatMessage>(count)
                repeat(count) {
                    val id = readString(data, MAX_ID_BYTES)
                    val timestamp = data.readLong()
                    val fromCaptain = data.readBoolean()
                    val text = readString(data, MAX_TEXT_BYTES)
                    val message = ChatMessage(id, text, fromCaptain, timestamp)
                    ChatMessageRules.validate(message)
                    if (!seen.add(id)) throw IllegalArgumentException("Duplicate message ID")
                    messages.add(message)
                }
                if (data.read() != -1) throw IllegalArgumentException("Unexpected trailing archive data")
                return messages
            }
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("Malformed conversation archive", error)
        }
    }

    private fun writeString(output: DataOutputStream, value: String, maxBytes: Int) {
        val bytes = value.toByteArray(StandardCharsets.UTF_8)
        require(bytes.isNotEmpty() && bytes.size <= maxBytes) { "Invalid string length" }
        output.writeInt(bytes.size)
        output.write(bytes)
    }

    private fun readString(input: DataInputStream, maxBytes: Int): String {
        val length = input.readInt()
        if (length < 1 || length > maxBytes) throw IllegalArgumentException("Invalid string length")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return try {
            StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (error: Exception) {
            throw IllegalArgumentException("Invalid UTF-8 text", error)
        }
    }
}
