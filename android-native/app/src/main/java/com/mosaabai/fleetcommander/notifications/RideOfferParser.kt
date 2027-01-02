package com.mosaabai.fleetcommander.notifications

import java.util.Locale

/**
 * Turns the visible text of a driver-app offer into structured fields.
 *
 * The parser reads only what is on the screen. It never infers a value that is
 * absent, and it keeps the two legs of an offer apart because the approach leg
 * is unpaid and the platforms show it in a different unit.
 *
 * Observed layouts this covers (captured from the driver's own handset):
 *  - Wasalny single offer: `76.20 ج.م.` / `عمولة 8.00%` / `3 د (240 م)` / `13 د (4.6 كم)`
 *  - Wasalny offer list:  `(7 د 2 كم)` / `(30 د 31.3 كم)` plus bid chips `217 ج.م.`
 *  - Uber offer card:     `١٠٠,١٦ ج.م.` / `7.70 ج.م./كم تقريبًا` /
 *                         `على بعد 6 د (3.1 كم)` / `مشوار لمدة 17 د (لمسافة 9.9 كم)`
 */
object RideOfferParser {
    private const val MAX_INPUT_CHARS = 1_200
    private const val MAX_METERS = 5_000.0
    private const val MIN_BID_RAISE_RATIO = 0.02
    private const val MAX_BID_MULTIPLE = 3.0

    private val offerPatterns = listOf(
        Regex("""\bnew\s+(?:ride|trip|request|booking)\b""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:ride|trip)\s+request\b""", RegexOption.IGNORE_CASE),
        Regex("""\brequest\s+(?:a\s+)?ride\b""", RegexOption.IGNORE_CASE),
        Regex("""طلب\s+(?:رحلة|مشوار)"""),
        Regex("""(?:رحلة|مشوار)\s+جديدة"""),
        Regex("""عرض\s+رحلة"""),
        Regex("""رحلة\s+متاحة"""),
        Regex("""طلبات\s+المشاوير"""),
    )

    /** A button or label that only appears on a live offer surface. */
    private val offerActionPattern = Regex(
        """(?i)\b(?:accept|confirm|match)\b|قبول|تطابق|تأكيد|الاستلام|التوصيل|على\s+بعد|مشوار\s+لمدة""",
    )

    private const val AMOUNT = """[0-9][0-9.,]*"""
    private const val CURRENCY = """(?:EGP|LE|ج\.?م\.?|جنيه(?:ات)?)"""

    private val farePrefix = Regex("""(?i)($CURRENCY)\s*($AMOUNT)""")
    private val fareSuffix = Regex("""(?i)($AMOUNT)\s*($CURRENCY)""")

    /** `7.70 ج.م./كم تقريبًا` is a displayed unit rate, not the offer fare. */
    private val perKilometerTail = Regex("""^\s*/\s*(?:كم|كيلومتر|km)""", RegexOption.IGNORE_CASE)

    /** A visible bid chip or counter-offer control on the card. */
    private val bidChipMarker = Regex("""(?i)زايد|مزايدة|bid|offer\s+your""")

    private val commissionPattern = Regex("""عمولة\s*([0-9]+(?:[.,][0-9]+)?)\s*%""")

    private val distancePattern = Regex(
        """(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:km|kms|kilometers?|kilometres?|كم|كيلومتر|كيلومترات)""",
    )
    private val meterPattern = Regex(
        """(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:متر|م|m)\b""",
    )

    /** One `minutes → distance` pair, with a short filler such as `(لمسافة `. */
    private val legPattern = Regex(
        """(?i)([0-9]+(?:[.,][0-9]+)?)\s*(?:د|دقيقة|دقائق|دق|min|mins|minute|minutes)\b"""
            + """[^0-9\n]{0,18}?"""
            + """([0-9]+(?:[.,][0-9]+)?)\s*(km|kms|kilometers?|kilometres?|كم|كيلومتر|كيلومترات|متر|م)\b""",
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

    private val systemTokens = listOf(
        Regex("""\bflex\b""", RegexOption.IGNORE_CASE) to RideProviderSystem.FLEX,
        Regex("""\bwasalny\b""", RegexOption.IGNORE_CASE) to RideProviderSystem.WASALNY,
        Regex("""واصلني|واصلنى""") to RideProviderSystem.WASALNY,
        Regex("""\bdidi\b""", RegexOption.IGNORE_CASE) to RideProviderSystem.DIDI,
        Regex("""ديدي""") to RideProviderSystem.DIDI,
        Regex("""\buber\b""", RegexOption.IGNORE_CASE) to RideProviderSystem.UBER,
    )

    fun parse(
        sourcePackage: String,
        title: String?,
        body: String?,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean = false,
    ): RideOfferEvent? = parseAll(
        sourcePackage = sourcePackage,
        title = title,
        body = body,
        receivedAtEpochMillis = receivedAtEpochMillis,
        stableId = stableId,
        screenContext = screenContext,
    ).firstOrNull()

    fun parse(
        provider: RideProvider,
        title: String?,
        body: String?,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean = false,
    ): RideOfferEvent? = parseAll(
        provider = provider,
        title = title,
        body = body,
        receivedAtEpochMillis = receivedAtEpochMillis,
        stableId = stableId,
        screenContext = screenContext,
    ).firstOrNull()

    /**
     * Parses every offer card visible at once. A list screen shows several
     * offers; reading only the first one would drop the better one.
     */
    fun parseAll(
        sourcePackage: String,
        title: String?,
        body: String?,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean = false,
    ): List<RideOfferEvent> {
        val provider = RideProvider.fromPackageName(sourcePackage) ?: return emptyList()
        return parseAll(
            provider = provider,
            sourcePackage = sourcePackage,
            title = title,
            body = body,
            receivedAtEpochMillis = receivedAtEpochMillis,
            stableId = stableId,
            screenContext = screenContext,
        )
    }

    /**
     * Parses for an already-resolved source app. The intake gate stays in the
     * package lookup above; this entry point lets a caller that resolved the app
     * itself (and tests) parse without a package name.
     */
    fun parseAll(
        provider: RideProvider,
        sourcePackage: String = provider.packageName,
        title: String?,
        body: String?,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean = false,
    ): List<RideOfferEvent> {
        val text = normalizeDigits(
            listOfNotNull(title, body).joinToString("\n").take(MAX_INPUT_CHARS),
        ).trim()
        if (text.isBlank()) return emptyList()

        val cards = splitCards(text)
        return cards.mapIndexedNotNull { index, card ->
            parseCard(
                provider = provider,
                sourcePackage = sourcePackage,
                card = card,
                receivedAtEpochMillis = receivedAtEpochMillis,
                stableId = if (cards.size == 1) stableId else "$stableId-$index",
                screenContext = screenContext,
            )
        }
    }

    private fun parseCard(
        provider: RideProvider,
        sourcePackage: String,
        card: String,
        receivedAtEpochMillis: Long,
        stableId: String,
        screenContext: Boolean,
    ): RideOfferEvent? {
        val (fareAmount, currency, fareIndex) = extractFare(card)
        val commission = commissionPattern.find(card)?.groupValues?.getOrNull(1)?.let(::parseAmount)
        val legs = extractLegs(card)
        val (pickup, destination) = extractRoute(card)

        val singleDistance = distancePattern.find(card)?.groupValues?.getOrNull(1)?.let(::parseAmount)
        val singleDistanceMeaning = when {
            Regex("""(?i)\b(?:to\s+pickup|pickup\s+distance)\b""").containsMatchIn(card) ||
                card.contains("إلى نقطة الاستلام") ||
                card.contains("مسافة الاستلام") -> RideDistanceMeaning.TO_PICKUP
            Regex("""(?i)\b(?:trip|ride)\s+distance\b""").containsMatchIn(card) ||
                card.contains("مسافة الرحلة") -> RideDistanceMeaning.TRIP
            else -> RideDistanceMeaning.UNKNOWN
        }

        val explicitOffer = offerPatterns.any { it.containsMatchIn(card) }
        val hasActionMarker = offerActionPattern.containsMatchIn(card)
        // A card that shows the legs and the buttons is an offer even before its
        // price paints. Dropping it here is what made a real offer look like a
        // dead app, so it parses as a price-less offer and the verdict says
        // «مفيش حكم» instead of saying nothing.
        val screenOfferSignal = screenContext &&
            (legs.tripDistanceKm != null || singleDistance != null) &&
            (hasActionMarker || legs.pickupDistanceKm != null || pickup != null || destination != null)
        if (!explicitOffer && !screenOfferSignal) return null

        val paidLegKm = legs.tripDistanceKm ?: singleDistance
        val distanceMeaning = when {
            legs.tripDistanceKm != null -> RideDistanceMeaning.TRIP
            legs.pickupDistanceKm != null && singleDistance == null -> RideDistanceMeaning.TO_PICKUP
            else -> singleDistanceMeaning
        }

        val system = extractSystem(card, provider)
        val bids = extractBidOptions(card, fareAmount, fareIndex, system)

        val hasUsefulDetails = fareAmount != null || paidLegKm != null ||
            !pickup.isNullOrBlank() || !destination.isNullOrBlank()

        return RideOfferEvent(
            id = stableId.take(128),
            provider = provider,
            sourcePackage = sourcePackage,
            receivedAtEpochMillis = receivedAtEpochMillis,
            fareAmount = fareAmount,
            currency = currency,
            distanceKm = paidLegKm,
            distanceMeaning = distanceMeaning,
            pickup = pickup,
            destination = destination,
            parseStatus = if (hasUsefulDetails) {
                RideOfferParseStatus.DETECTED_WITH_DETAILS
            } else {
                RideOfferParseStatus.DETECTED_PARTIAL
            },
            system = system,
            pickupEtaMinutes = legs.pickupEtaMinutes,
            pickupDistanceKm = legs.pickupDistanceKm,
            tripDurationMinutes = legs.tripDurationMinutes,
            tripDistanceKm = legs.tripDistanceKm,
            commissionPercentOnScreen = commission,
            fareIncludesServiceFees = card.contains("شامل رسوم الخدمة"),
            bidOptionsEgp = bids,
        )
    }

    private data class Legs(
        val pickupEtaMinutes: Double? = null,
        val pickupDistanceKm: Double? = null,
        val tripDurationMinutes: Double? = null,
        val tripDistanceKm: Double? = null,
    )

    private fun extractLegs(card: String): Legs {
        val pairs = legPattern.findAll(card).mapNotNull { match ->
            val minutes = parseAmount(match.groupValues[1]) ?: return@mapNotNull null
            val rawDistance = parseAmount(match.groupValues[2]) ?: return@mapNotNull null
            val unit = match.groupValues[3].lowercase(Locale.ROOT)
            val kilometers = when (unit) {
                "م", "متر" -> {
                    if (rawDistance > MAX_METERS) return@mapNotNull null
                    rawDistance / 1_000.0
                }
                else -> rawDistance
            }
            if (kilometers < 0.0 || kilometers > 200.0) return@mapNotNull null
            if (minutes < 0.0 || minutes > 1_440.0) return@mapNotNull null
            Triple(minutes, kilometers, match.range.first)
        }.toList()

        if (pairs.isEmpty()) return Legs()

        // Explicit labels win over position when the card spells them out.
        val pickupMarker = Regex("""على\s+بعد|إلى\s+نقطة\s+الاستلام|pickup""", RegexOption.IGNORE_CASE)
        val tripMarker = Regex("""مشوار\s+لمدة|لمسافة|مسافة\s+الرحلة|trip""", RegexOption.IGNORE_CASE)
        var pickupPair: Triple<Double, Double, Int>? = null
        var tripPair: Triple<Double, Double, Int>? = null
        for (pair in pairs) {
            val windowStart = (pair.third - 24).coerceAtLeast(0)
            val before = card.substring(windowStart, pair.third)
            when {
                tripPair == null && tripMarker.containsMatchIn(before) -> tripPair = pair
                pickupPair == null && pickupMarker.containsMatchIn(before) -> pickupPair = pair
            }
        }
        for (pair in pairs) {
            if (pair === pickupPair || pair === tripPair) continue
            if (pickupPair == null) pickupPair = pair else if (tripPair == null) tripPair = pair
        }
        // A single pair on a card with no labels is the paid trip.
        if (tripPair == null && pickupPair != null && pairs.size == 1) {
            tripPair = pickupPair
            pickupPair = null
        }

        return Legs(
            pickupEtaMinutes = pickupPair?.first,
            pickupDistanceKm = pickupPair?.second,
            tripDurationMinutes = tripPair?.first,
            tripDistanceKm = tripPair?.second,
        )
    }

    private fun extractFare(text: String): Triple<Double?, String?, Int> {
        val candidates = mutableListOf<Triple<Double, String, Int>>()

        farePrefix.findAll(text).forEach { match ->
            val amount = parseAmount(match.groupValues[2]) ?: return@forEach
            if (isPerKilometer(text, match.range.last + 1)) return@forEach
            candidates += Triple(amount, match.groupValues[1], match.range.first)
        }
        fareSuffix.findAll(text).forEach { match ->
            val amount = parseAmount(match.groupValues[1]) ?: return@forEach
            if (isPerKilometer(text, match.range.last + 1)) return@forEach
            candidates += Triple(amount, match.groupValues[2], match.range.first)
        }

        val fare = candidates.minByOrNull { it.third } ?: return Triple(null, null, -1)
        return Triple(fare.first, currencyOf(fare.second), fare.third)
    }

    private fun isPerKilometer(text: String, fromIndex: Int): Boolean {
        val tail = text.substring(fromIndex.coerceAtMost(text.length))
        return perKilometerTail.containsMatchIn(tail)
    }

    /**
     * Numbers that follow the fare on a bidding card are the platform's suggested bids.
     *
     * Only a bidding system carries them, and a real bid is a raise on the shown fare:
     * a wallet balance or a promo credit on the same screen is neither. Both guards
     * matter — an Uber card carries a balance and a discount, and reading those as
     * bids produced a suggested bid of 1,234 EGP.
     */
    private fun extractBidOptions(
        text: String,
        fare: Double?,
        fareIndex: Int,
        system: RideProviderSystem,
    ): List<Double> {
        if (fare == null || fareIndex < 0) return emptyList()
        if (!system.isBiddingSystem && !bidChipMarker.containsMatchIn(text)) return emptyList()
        val lowerBound = fare * (1.0 + MIN_BID_RAISE_RATIO)
        val upperBound = fare * MAX_BID_MULTIPLE
        val bids = mutableListOf<Double>()
        fareSuffix.findAll(text).forEach { match ->
            if (match.range.first <= fareIndex) return@forEach
            val amount = parseAmount(match.groupValues[1]) ?: return@forEach
            if (isPerKilometer(text, match.range.last + 1)) return@forEach
            if (amount < lowerBound || amount > upperBound) return@forEach
            if (bids.none { kotlin.math.abs(it - amount) < 0.01 }) bids += amount
        }
        return bids.sorted()
    }

    private fun extractSystem(text: String, provider: RideProvider): RideProviderSystem {
        val first = systemTokens
            .mapNotNull { (regex, system) ->
                regex.find(text)?.range?.first?.let { it to system }
            }
            .minByOrNull { it.first }
            ?.second
        return first ?: RideProviderSystem.fromProvider(provider)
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

    /**
     * Splits a list screen at its card badges. A screen without a badge stays
     * one card, which is the single-offer layout.
     */
    private fun splitCards(text: String): List<String> {
        val badgeStarts = systemTokens
            .flatMap { (regex, _) -> regex.findAll(text).map { it.range.first }.toList() }
            .distinct()
            .sorted()
        if (badgeStarts.size <= 1) return listOf(text)

        val starts = mutableListOf<Int>()
        for (start in badgeStarts) {
            if (starts.isEmpty() || start - starts.last() > 40) starts += start
        }
        if (starts.size <= 1) return listOf(text)
        return starts.mapIndexed { index, start ->
            val end = starts.getOrNull(index + 1) ?: text.length
            text.substring(start, end)
        }
    }

    private fun cleanPlace(value: String): String? =
        value.trim()
            .trim(',', '.', ';', ':', '،', '؛', '-', '–', '|')
            .take(100)
            .takeIf { it.length >= 2 }

    private fun currencyOf(raw: String): String? = when (
        raw.uppercase(Locale.ROOT).replace(".", "").replace(" ", "")
    ) {
        "EGP", "LE", "جنيه", "جنيهات", "جم" -> "EGP"
        else -> null
    }

    /**
     * Reads a displayed amount. Arabic digits are normalized first; a comma is
     * read as a decimal separator only when it is the single separator with one
     * or two digits after it, otherwise it groups thousands.
     */
    internal fun parseAmount(raw: String): Double? {
        val cleaned = raw
            .replace('\u060C', ',')
            .replace('\u066C', ',')
            .replace('\u066B', '.')
            .replace("\u00A0", "")
            .trim()
        if (cleaned.isEmpty()) return null
        val normalized = if (cleaned.contains('.')) {
            cleaned.replace(",", "")
        } else {
            val separatorIndex = cleaned.lastIndexOf(',')
            val singleSeparator = cleaned.count { it == ',' } == 1
            val decimals = cleaned.length - separatorIndex - 1
            if (separatorIndex > 0 && singleSeparator && decimals in 1..2) {
                cleaned.replace(',', '.')
            } else {
                cleaned.replace(",", "")
            }
        }
        return normalized.toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    }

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
