package com.mosaabai.fleetcommander.core

object ConversationMergePolicy {
    /**
     * Existing local entries win on ID conflicts; imported entries are added without deleting local data.
     * The final list is chronological and bounded by the archive's maximum record count.
     */
    fun merge(existing: List<ChatMessage>, imported: List<ChatMessage>): List<ChatMessage> {
        require(existing.size <= ChatMessageRules.MAX_MESSAGES) { "Too many existing messages" }
        require(imported.size <= ChatMessageRules.MAX_MESSAGES) { "Too many imported messages" }

        val merged = LinkedHashMap<String, ChatMessage>(existing.size + imported.size)
        existing.forEach { message ->
            ChatMessageRules.validate(message)
            require(!merged.containsKey(message.id)) { "Duplicate existing message ID" }
            merged[message.id] = message
        }
        val importedIds = HashSet<String>(imported.size)
        imported.forEach { message ->
            ChatMessageRules.validate(message)
            require(importedIds.add(message.id)) { "Duplicate imported message ID" }
            merged.putIfAbsent(message.id, message)
        }

        if (merged.size > ChatMessageRules.MAX_MESSAGES) {
            throw IllegalArgumentException("Merged conversation exceeds the message limit")
        }
        return merged.values.sortedWith(compareBy<ChatMessage> { it.createdAtEpochMillis }.thenBy { it.id })
    }
}
