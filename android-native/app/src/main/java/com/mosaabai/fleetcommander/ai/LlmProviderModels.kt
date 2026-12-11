package com.mosaabai.fleetcommander.ai

enum class LlmProvider(val displayName: String) {
    GROQ("Groq"),
    GEMINI("Google Gemini"),
}

enum class ModelKind(val arabicLabel: String) {
    CHAT("محادثة وتوليد نص"),
    SPEECH_TO_TEXT("تحويل صوت إلى نص"),
    TEXT_TO_SPEECH("تحويل نص إلى صوت"),
    EMBEDDING("تضمين وبحث دلالي"),
    MODERATION("سلامة وتصنيف"),
    OTHER("وظيفة متخصصة"),
}

data class ProviderModel(
    val provider: LlmProvider,
    val id: String,
    val displayName: String,
    val description: String?,
    val owner: String?,
    val kind: ModelKind,
    val active: Boolean,
    val contextWindow: Int?,
    val maxOutputTokens: Int?,
    val supportedMethods: List<String> = emptyList(),
    val thinkingSupported: Boolean? = null,
    val catalogChatCompatible: Boolean,
    val requiresSmokeTest: Boolean,
)

data class ProviderCatalog(
    val provider: LlmProvider,
    val models: List<ProviderModel>,
    val totalListed: Int,
    val excludedFromChat: Int,
)

object ModelRecommendation {
    fun rank(models: List<ProviderModel>): List<ProviderModel> =
        models.filter { it.active && it.catalogChatCompatible }
            .sortedWith(
                compareByDescending<ProviderModel> { score(it) }
                    .thenByDescending { it.maxOutputTokens ?: 0 }
                    .thenByDescending { it.contextWindow ?: 0 }
                    .thenBy { it.id },
            )

    fun score(model: ProviderModel): Int {
        if (!model.active || !model.catalogChatCompatible) return Int.MIN_VALUE
        var result = 100
        val context = model.contextWindow ?: 0
        val output = model.maxOutputTokens ?: 0
        result += when {
            context >= 128_000 -> 20
            context >= 32_000 -> 15
            context >= 16_000 -> 10
            context >= 8_000 -> 5
            else -> 0
        }
        result += when {
            output >= 16_000 -> 15
            output >= 8_000 -> 12
            output >= 4_000 -> 8
            output >= 1_000 -> 4
            else -> 0
        }
        val id = model.id.lowercase()
        val description = model.description.orEmpty().lowercase()
        if (listOf("flash", "instant", "fast", "mini", "8b", "20b").any(id::contains)) result += 12
        if (listOf("fast", "low latency", "real-time").any(description::contains)) result += 8
        if (model.thinkingSupported == true) result += 5
        return result
    }

    fun reasons(model: ProviderModel): List<String> {
        val reasons = mutableListOf<String>()
        reasons += if (model.provider == LlmProvider.GEMINI) {
            "واجهة المزود تعلن دعم generateContent"
        } else {
            "النموذج ظاهر في كتالوج المفتاح؛ يلزم اختبار دردشة مصغّر للتأكيد"
        }
        model.contextWindow?.let { reasons += "نافذة سياق: ${"%,d".format(it)} token" }
        model.maxOutputTokens?.let { reasons += "حد المخرجات: ${"%,d".format(it)} token" }
        if (model.thinkingSupported == true) reasons += "يدعم التفكير وفق بيانات المزود"
        if (model.id.lowercase().let { id ->
                listOf("flash", "instant", "fast", "mini", "8b", "20b").any(id::contains)
            }
        ) {
            reasons += "ترشيح سرعة مبدئي مستنتج من فئة/اسم النموذج، وليس قياسًا فعليًا"
        }
        return reasons
    }

    fun groqKind(modelId: String): ModelKind {
        val id = modelId.lowercase()
        return when {
            "whisper" in id || "speech-to-text" in id || "asr" in id -> ModelKind.SPEECH_TO_TEXT
            "orpheus" in id || "text-to-speech" in id || "-tts" in id -> ModelKind.TEXT_TO_SPEECH
            "embedding" in id || "embed" in id -> ModelKind.EMBEDDING
            "guard" in id || "moderation" in id -> ModelKind.MODERATION
            else -> ModelKind.CHAT
        }
    }
}
