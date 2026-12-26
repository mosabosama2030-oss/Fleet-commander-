package com.mosaabai.fleetcommander.intelligence

/**
 * Knowledge memory: notes the captain asks to keep. They are read back from the saved
 * conversation, so there is no second store and "delete all local data" removes them too.
 */
object CaptainNotes {
    private const val SHOWN = 10
    private val SAVE = setOf("افتكر", "إفتكر")
    private val LIST = listOf("فاكر ايه", "ملاحظاتي ايه", "اعرض ملاحظاتي")
    private val FORGET = listOf("انسي ملاحظاتي", "امسح ملاحظاتي")

    fun answer(question: String, earlierQuestions: List<String>): String? {
        noteIn(question)?.let { return "حفظت: $it" }
        val text = CaptainQuestionRouter.normalize(question)
        if (FORGET.any(text::startsWith)) {
            return "مسحت الملاحظات من القائمة. الرسايل نفسها لسه في المحادثة."
        }
        if (LIST.none(text::contains)) return null
        val notes = notes(earlierQuestions)
        return if (notes.isEmpty()) {
            "مفيش ملاحظات محفوظة. اكتب: افتكر ان ..."
        } else {
            notes.takeLast(SHOWN).joinToString("\n") { "• $it" }
        }
    }

    /** Oldest first; a forget command drops everything written before it. */
    fun notes(captainMessages: List<String>): List<String> {
        val kept = mutableListOf<String>()
        for (message in captainMessages) {
            val text = CaptainQuestionRouter.normalize(message)
            if (FORGET.any(text::startsWith)) kept.clear() else noteIn(message)?.let(kept::add)
        }
        return kept
    }

    private fun noteIn(message: String): String? {
        val parts = message.trim().split(Regex("\\s+"), limit = 2)
        if (parts.size < 2 || parts[0] !in SAVE) return null
        val note = parts[1].removePrefix("إن ").removePrefix("ان ").removePrefix("أن ").trim()
        return note.takeIf { it.isNotEmpty() }
    }
}
