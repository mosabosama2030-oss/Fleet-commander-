package com.mosaabai.fleetcommander.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets

/**
 * Versioned archive for encrypted local app data.
 * It accepts the legacy FCMS conversation-only format and promotes it to an empty shift history.
 */
object FleetAppArchiveCodec {
    private val magic = byteArrayOf(0x46, 0x43, 0x41, 0x53) // FCAS
    private val legacyMagic = byteArrayOf(0x46, 0x43, 0x4D, 0x53) // FCMS
    const val VERSION = 1
    const val MAX_ARCHIVE_BYTES = ConversationArchiveCodec.MAX_ARCHIVE_BYTES + 256 * 1024
    private const val SHIFT_ID_BYTES = 36

    fun encode(state: FleetAppState): ByteArray {
        require(state.shiftSessions.size <= ShiftSessionRules.MAX_SESSIONS) { "Too many shift sessions" }
        ShiftSessionRules.validateAll(state.shiftSessions)
        val messages = ConversationArchiveCodec.encode(state.messages)
        val output = ByteArrayOutputStream()
        DataOutputStream(output).use { data ->
            data.write(magic)
            data.writeByte(VERSION)
            data.writeInt(messages.size)
            data.write(messages)
            data.writeInt(state.shiftSessions.size)
            state.shiftSessions.forEach { session ->
                ShiftSessionRules.validate(session)
                val idBytes = session.id.toByteArray(StandardCharsets.US_ASCII)
                require(idBytes.size == SHIFT_ID_BYTES) { "Invalid shift ID length" }
                data.write(idBytes)
                data.writeLong(session.startedAtEpochMillis)
                data.writeBoolean(session.endedAtEpochMillis != null)
                session.endedAtEpochMillis?.let(data::writeLong)
                data.writeLong(session.accumulatedPauseMillis)
                data.writeBoolean(session.pauseStartedAtEpochMillis != null)
                session.pauseStartedAtEpochMillis?.let(data::writeLong)
                data.writeLong(session.lastTransitionAtEpochMillis)
            }
        }
        val result = output.toByteArray()
        require(result.size <= MAX_ARCHIVE_BYTES) { "App archive exceeds the size limit" }
        return result
    }

    fun decode(encoded: ByteArray): FleetAppState {
        if (encoded.isEmpty() || encoded.size > MAX_ARCHIVE_BYTES) {
            throw IllegalArgumentException("Invalid app archive size")
        }
        if (startsWith(encoded, legacyMagic)) {
            return FleetAppState(
                messages = ConversationArchiveCodec.decode(encoded),
                shiftSessions = emptyList(),
            )
        }

        try {
            DataInputStream(ByteArrayInputStream(encoded)).use { data ->
                val foundMagic = ByteArray(magic.size)
                data.readFully(foundMagic)
                if (!foundMagic.contentEquals(magic)) throw IllegalArgumentException("Invalid app archive header")
                val version = data.readUnsignedByte()
                if (version != VERSION) throw IllegalArgumentException("Unsupported app archive version")

                val messageLength = data.readInt()
                if (messageLength < 1 ||
                    messageLength > ConversationArchiveCodec.MAX_ARCHIVE_BYTES ||
                    messageLength > data.available()
                ) {
                    throw IllegalArgumentException("Invalid conversation section length")
                }
                val messageBytes = ByteArray(messageLength)
                data.readFully(messageBytes)
                val messages = ConversationArchiveCodec.decode(messageBytes)
                messageBytes.fill(0)

                val shiftCount = data.readInt()
                if (shiftCount < 0 || shiftCount > ShiftSessionRules.MAX_SESSIONS) {
                    throw IllegalArgumentException("Invalid shift count")
                }
                val shifts = ArrayList<ShiftSession>(shiftCount)
                repeat(shiftCount) {
                    val idBytes = ByteArray(SHIFT_ID_BYTES)
                    data.readFully(idBytes)
                    val id = String(idBytes, StandardCharsets.US_ASCII)
                    val startedAt = data.readLong()
                    val endedAt = if (data.readBoolean()) data.readLong() else null
                    val accumulatedPause = data.readLong()
                    val pauseStartedAt = if (data.readBoolean()) data.readLong() else null
                    val lastTransitionAt = data.readLong()
                    val session = ShiftSession(
                        id = id,
                        startedAtEpochMillis = startedAt,
                        endedAtEpochMillis = endedAt,
                        accumulatedPauseMillis = accumulatedPause,
                        pauseStartedAtEpochMillis = pauseStartedAt,
                        lastTransitionAtEpochMillis = lastTransitionAt,
                    )
                    ShiftSessionRules.validate(session)
                    shifts.add(session)
                }
                if (data.read() != -1) throw IllegalArgumentException("Unexpected trailing app archive data")
                ShiftSessionRules.validateAll(shifts)
                return FleetAppState(messages, shifts)
            }
        } catch (error: IllegalArgumentException) {
            throw error
        } catch (error: Exception) {
            throw IllegalArgumentException("Malformed app archive", error)
        }
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        return prefix.indices.all { bytes[it] == prefix[it] }
    }
}
