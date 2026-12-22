package com.mosaabai.fleetcommander.ai

/**
 * Conservative local checks for common direct identifiers before unpaid-provider requests.
 * This is a limited pattern guard, not a general-purpose detector of personal or confidential
 * information. The UI must still tell users not to send names, addresses, private records,
 * or any content they would not disclose to the provider.
 */
internal object ExternalPromptPrivacyPolicy {
    private val emailPattern = Regex("(?i)(?<![A-Z0-9._%+-])[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,}(?![A-Z0-9.-])")
    private val egyptMobilePattern = Regex("(?<!\\d)(?:\\+?20[\\s-]?)?0?1[0125](?:[\\s-]?\\d){8}(?!\\d)")
    private val nationalIdPattern = Regex("(?<!\\d)\\d{14}(?!\\d)")
    private val cardPattern = Regex("(?<!\\d)(?:\\d[ -]?){13,19}(?!\\d)")
    private val apiSecretPattern = Regex("(?i)\\b(?:AIza[0-9A-Za-z_-]{20,}|gsk_[0-9A-Za-z_-]{12,}|sk-[0-9A-Za-z_-]{12,})")
    private val coordinatePairPattern = Regex("(?<!\\d)-?\\d{1,2}\\.\\d{3,}\\s*,\\s*-?\\d{1,3}\\.\\d{3,}(?!\\d)")

    fun violationCode(text: String): String? {
        val normalized = normalizeArabicDigits(text)
        if (emailPattern.containsMatchIn(normalized)) return "EMAIL_ADDRESS"
        if (egyptMobilePattern.containsMatchIn(normalized)) return "PHONE_NUMBER"
        if (nationalIdPattern.containsMatchIn(normalized)) return "NATIONAL_ID"
        if (apiSecretPattern.containsMatchIn(normalized)) return "API_SECRET"
        if (coordinatePairPattern.containsMatchIn(normalized)) return "PRECISE_COORDINATES"
        if (cardPattern.findAll(normalized).any { match -> passesLuhn(match.value.filter(Char::isDigit)) }) {
            return "PAYMENT_CARD"
        }
        return null
    }

    private fun normalizeArabicDigits(text: String): String = buildString(text.length) {
        text.forEach { char ->
            val normalized = when (char.code) {
                in 0x0660..0x0669 -> ('0'.code + char.code - 0x0660).toChar()
                in 0x06F0..0x06F9 -> ('0'.code + char.code - 0x06F0).toChar()
                else -> char
            }
            append(normalized)
        }
    }

    fun requireSafe(text: String) {
        val code = violationCode(text) ?: return
        throw ProviderApiException(
            httpStatus = null,
            providerCode = "PROMPT_PRIVACY_BLOCKED_$code",
            message = "أوقف Fleet Commander الإرسال لأن السؤال يحتوي على نمط قد يكون بيانات شخصية أو سرية ($code). احذف البيانات الخاصة وأعد صياغة السؤال دونها.",
        )
    }

    private fun passesLuhn(number: String): Boolean {
        if (number.length !in 13..19 || number.all { it == number.first() }) return false
        var sum = 0
        var doubleDigit = false
        for (index in number.lastIndex downTo 0) {
            var digit = number[index].digitToInt()
            if (doubleDigit) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
            doubleDigit = !doubleDigit
        }
        return sum % 10 == 0
    }
}
