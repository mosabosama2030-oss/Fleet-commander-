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
    IMAGE_GENERATION("إنشاء صور"),
    VIDEO_GENERATION("إنشاء فيديو"),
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
        // Operational profile: prioritize responsive chat with adequate, not maximal, context/output.
        result += when {
            context >= 128_000 -> 15
            context >= 32_000 -> 12
            context >= 8_000 -> 8
            else -> 0
        }
        result += when {
            output >= 8_000 -> 10
            output >= 4_000 -> 8
            output >= 1_000 -> 5
            else -> 0
        }
        val id = model.id.lowercase()
        val description = model.description.orEmpty().lowercase()
        if (listOf("flash", "instant", "fast", "mini", "8b").any(id::contains)) result += 18
        if (listOf("fast", "low latency", "real-time").any(description::contains)) result += 10
        if (model.thinkingSupported == true) result += 3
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
                listOf("flash", "instant", "fast", "mini", "8b").any(id::contains)
            }
        ) {
            reasons += "ترشيح أولي للسرعة من فئة/اسم النموذج؛ ليس قياس زمن استجابة"
        }
        reasons += "الأولوية التشغيلية: استجابة سريعة وسياق ومخرجات كافيان، لا أكبر رقم فقط"

        return reasons
    }

    fun geminiKind(modelId: String, displayName: String, methods: List<String>): ModelKind {
        val id = modelId.lowercase()
        val label = displayName.lowercase()
        return when {
            "embedcontent" in methods || "embedding" in id || "embedding" in label -> ModelKind.EMBEDDING
            "transcribe" in id || "speech-to-text" in id || "transcribe" in label || "speech-to-text" in label ->
                ModelKind.SPEECH_TO_TEXT
            "text-to-speech" in id || "tts" in id || "text-to-speech" in label ->
                ModelKind.TEXT_TO_SPEECH
            "imagen" in id || "image generation" in label -> ModelKind.IMAGE_GENERATION
            "veo" in id || "video generation" in label -> ModelKind.VIDEO_GENERATION
            "generateContent" in methods -> ModelKind.CHAT
            else -> ModelKind.OTHER
        }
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
