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
    ): RideOfferEvent? {
        val provider = RideProvider.fromPackageName(sourcePackage) ?: return null
        val text = normalizeDigits(
            listOfNotNull(title, body)
                .joinToString("\n")
                .take(MAX_INPUT_CHARS),
        ).trim()
        if (text.isBlank() || offerPatterns.none { it.containsMatchIn(text) }) return null

        val (fareAmount, currency) = extractFare(text)
        val (pickup, destination) = extractRoute(text)
        // Multiple distance values cannot be represented safely by this single-distance model.
        // Preserve no distance rather than pairing the first value with the wrong label.
        val distanceMatches = distancePattern.findAll(text).toList()
        val distanceMatch = distanceMatches.singleOrNull()
        val distance = distanceMatch?.groupValues?.getOrNull(1)
            ?.replace(',', '.')
            ?.toDoubleOrNull()
            ?.takeIf { it.isFinite() && it > 0.0 }
        val distanceContext = distanceMatch?.let {
            text.substring(0, it.range.first).takeLast(80)
        }.orEmpty()
        val distanceMeaning = when {
            distanceMatch == null -> RideDistanceMeaning.UNKNOWN
            Regex("""(?i)\b(?:to\s+pickup|pickup\s+distance)\b""").containsMatchIn(distanceContext) ||
                distanceContext.contains("إلى نقطة الاستلام") ||
                distanceContext.contains("مسافة الاستلام") -> RideDistanceMeaning.TO_PICKUP
            Regex("""(?i)\b(?:trip|ride)\s+distance\b""").containsMatchIn(distanceContext) ||
                distanceContext.contains("مسافة الرحلة") -> RideDistanceMeaning.TRIP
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
        val prefixMatches = farePrefix.findAll(text).toList()
        val suffixMatches = fareSuffix.findAll(text).toList()
        // A notification may contain a base fare plus a bonus, tip, or another amount.
        // This parser does not know which amount is the driver's payable fare.
        if (prefixMatches.size + suffixMatches.size != 1) return null to null

        val isPrefix = prefixMatches.isNotEmpty()
        val match = if (isPrefix) prefixMatches.single() else suffixMatches.single()
        val rawAmount = if (isPrefix) match.groupValues[2] else match.groupValues[1]
        val rawCurrency = if (isPrefix) match.groupValues[1] else match.groupValues[2]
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
