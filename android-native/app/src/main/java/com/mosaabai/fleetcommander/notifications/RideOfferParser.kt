package com.mosaabai.fleetcommander.notifications

import java.util.Locale

object RideOfferParser {
    private const val MAX_INPUT_CHARS = 1_200

    private val offerPatterns = listOf(
        Regex("""\bnew\s+(?:ride|trip|request|booking)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:ride|trip)\s+request\b""", RegexOption.IGNORE_CASE),
        Regex("""\brequest\s+(?:a\s+)?ride\b""", RegexOption.IGNORE_CASE),
        Regex("""طلب\s+(?:رحلة|مشوار)"""),
        Regex("""(?:رحلة|مشوار)\s+جديدة"""),
        Regex("""عرض\s+رحلة"""),
        Regex("""رحلة\s+متاحة"""),
    )

    private val farePrefix = Regex(
        """(?i)(EGP|LE|ج\.?م\.?|جنيه(?:ات)?)\s*([0-9][0-9,]*(?:\.[0-9]{1,2})?)""",
    )
    private val fareSuffix = Regex(
        """(?i)([0-9][0-9,]*(?:\.[0-9]{1,2})?)\s*(EGP|LE|ج\.?م\.?|جنيه(?:ات)?)""",
    )
    private val distancePattern = Regex(
        """(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:km|kms|kilometers?|kilometres?|كم|كيلومتر|كيلومترات)""",
    )
    private val englishRoute = Regex(
        """(?i)\bfrom\s+(.{2,100}?)\s+to\s+(.{2,100}?)(?=\s*(?:[|•·]|$))""",
    )
    private val arabicRoute = Regex(
        """من\s+(.{2,100}?)\s+(?:إلى|الى)\s+(.{2,100}?)(?=\s*(?:[|•·]|$))""",
    )
    private val pickupLine = Regex(
        """(?im)^\s*(?:pickup|pick[- ]?up|from|الاستلام|نقطة الاستلام)\s*[:：-]\s*(.{2,100})\s*$""",
    )
    private val destinationLine = Regex(
        """(?im)^\s*(?:drop[- ]?off|dropoff|destination|to|الوجهة|التوصيل)\s*[:：-]\s*(.{2,100})\s*$""",
    )

    fun parse(
        sourcePackage: String,
        title: String?,
        body: String?,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean = false,
    ): RideOfferEvent? {
        val provider = RideProvider.fromPackageName(sourcePackage) ?: return null
        val text = normalizeDigits(
            listOfNotNull(title, body)
                .joinToString("\n")
                .take(MAX_INPUT_CHARS),
        ).trim()
        if (text.isBlank()) return null

        val (fareAmount, currency) = extractFare(text)
        val (pickup, destination) = extractRoute(text)
        val distanceMatch = distancePattern.find(text)
        val distance = distanceMatch?.groupValues?.getOrNull(1)
            ?.replace(',', '.')
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
        val explicitOffer = offerPatterns.any { it.containsMatchIn(text) }
        val screenActionOrRoute = pickup != null || destination != null ||
            Regex("""(?i)\b(?:accept|confirm|pickup|drop[- ]?off)\b""").containsMatchIn(text) ||
            Regex("""قبول|تأكيد|الاستلام|التوصيل""").containsMatchIn(text)
        val screenOfferSignal = screenContext &&
            fareAmount != null && distance != null && screenActionOrRoute
        if (!explicitOffer && !screenOfferSignal) return null

        val distanceMeaning = when {
            Regex("""(?i)\b(?:to\s+pickup|pickup\s+distance)\b""").containsMatchIn(text) ||
                text.contains("إلى نقطة الاستلام") ||
                text.contains("مسافة الاستلام") -> RideDistanceMeaning.TO_PICKUP
            Regex("""(?i)\b(?:trip|ride)\s+distance\b""").containsMatchIn(text) ||
                text.contains("مسافة الرحلة") -> RideDistanceMeaning.TRIP
            else -> RideDistanceMeaning.UNKNOWN
        }

        val hasUsefulDetails = fareAmount != null || distance != null ||
            !pickup.isNullOrBlank() || !destination.isNullOrBlank()

        return RideOfferEvent(
            id = stableId.take(128),
            provider = provider,
            sourcePackage = sourcePackage,
            receivedAtEpochMillis = receivedAtEpochMillis,
            fareAmount = fareAmount,
            currency = currency,
            distanceKm = distance,
            distanceMeaning = distanceMeaning,
            pickup = pickup,
            destination = destination,
            parseStatus = if (hasUsefulDetails) {
                RideOfferParseStatus.DETECTED_WITH_DETAILS
            } else {
                RideOfferParseStatus.DETECTED_PARTIAL
            },
        )
    }

    private fun extractFare(text: String): Pair<Double?, String?> {
        val prefix = farePrefix.find(text)
        val suffix = if (prefix == null) fareSuffix.find(text) else null
        val match = prefix ?: suffix ?: return null to null
        val rawAmount = if (prefix != null) match.groupValues[2] else match.groupValues[1]
        val rawCurrency = if (prefix != null) match.groupValues[1] else match.groupValues[2]
        val amount = rawAmount.replace(",", "").toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
        val currency = when (rawCurrency.uppercase(Locale.ROOT).replace(".", "").replace(" ", "")) {
            "EGP", "LE", "جنيه", "جنيهات", "جم" -> "EGP"
            else -> null
        }
        return amount to currency
    }

    private fun extractRoute(text: String): Pair<String?, String?> {
        for (line in text.lines()) {
            val combined = englishRoute.find(line) ?: arabicRoute.find(line)
            if (combined != null) {
                val origin = cleanPlace(combined.groupValues[1])
                val destination = cleanPlace(combined.groupValues[2])
                if (origin != null || destination != null) return origin to destination
            }
        }
        val pickup = pickupLine.find(text)?.groupValues?.getOrNull(1)?.let(::cleanPlace)
        val destination = destinationLine.find(text)?.groupValues?.getOrNull(1)?.let(::cleanPlace)
        return pickup to destination
    }

    private fun cleanPlace(value: String): String? =
        value.trim()
            .trim(',', '.', ';', ':', '،', '؛', '-', '–', '|')
            .take(100)
            .takeIf { it.length >= 2 }

    private fun normalizeDigits(value: String): String = buildString(value.length) {
        value.forEach { char ->
            val normalized = when (char) {
                in '٠'..'٩' -> '0' + (char - '٠')
                in '۰'..'۹' -> '0' + (char - '۰')
                '٫' -> '.'
                '٬' -> ','
                else -> char
            }
            append(normalized)
        }
    }
}
