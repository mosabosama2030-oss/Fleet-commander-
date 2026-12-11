package com.mosaabai.fleetcommander.core

import java.nio.charset.StandardCharsets
import java.util.UUID

data class ChatMessage(
    val id: String,
    val text: String,
    val fromCaptain: Boolean,
    val createdAtEpochMillis: Long,
)

object ChatMessageRules {
    const val MAX_MESSAGES = 5_000
    const val MAX_TEXT_BYTES = 32 * 1024

    fun validate(message: ChatMessage) {
        val parsedId = try {
            UUID.fromString(message.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Message ID must be a canonical UUID")
        }
        require(parsedId.toString() == message.id) { "Message ID must be a canonical UUID" }
        require(message.createdAtEpochMillis >= 0L) { "Message timestamp cannot be negative" }
        require(message.text.isNotBlank()) { "Message text cannot be blank" }
        require(message.text.toByteArray(StandardCharsets.UTF_8).size <= MAX_TEXT_BYTES) {
            "Message text exceeds the size limit"
        }
    }
}
