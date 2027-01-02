package com.mosaabai.fleetcommander.notifications

/**
 * Reads the surge multiplier off the platform's own map screen.
 *
 * DiDi paints its surge areas as orange hexagons and labels them with a
 * multiplier such as `1.3 ~ 1.6x`. This reader takes a snapshot of the screen
 * tree and answers three questions, each with the evidence it was read from:
 *
 *  - what multiplier is on the screen now,
 *  - whether the driver is inside a surge area (and says "I don't know" when the
 *    tree carries no positional signal instead of guessing),
 *  - which text that answer came from.
 *
 * It reads no other app, keeps no raw screen text, and does not touch the offer
 * parser or the verdict engine. The tree model below is deliberately plain data
 * so the same reader can be tested without an Android device.
 *
 * What it cannot do, by design: a map whose hexagons are drawn on a canvas
 * exposes no text nodes. The reader then reports the multiplier only if a label
 * exists and leaves [SurgeScreenReading.insideSurgeZone] null, because a guess
 * about surge would move the verdict on a number nobody saw.
 */
object SurgeContextReader {

    /** Bounded walk: a map screen can carry hundreds of nodes and must stay cheap. */
    const val MAX_NODES: Int = 400

    /** Longest piece of screen text kept as evidence, so no raw screen is retained. */
    const val MAX_EVIDENCE_CHARS: Int = 60

    private const val MAX_SCAN_CHARS = 1_200
    private const val MIN_PLAUSIBLE_MULTIPLIER = 1.0
    private const val MAX_PLAUSIBLE_MULTIPLIER = 5.0

    /** Reads a screen tree. Use this overload whenever node bounds are available. */
    fun read(tree: ScreenNode?, observedAtEpochMillis: Long): SurgeScreenReading =
        compose(labelsOf(tree), observedAtEpochMillis)

    /**
     * Reads flattened screen text, the shape the accessibility service already
     * collects. No bounds means no geometry: inside-ness stays unknown unless the
     * screen says it in words.
     */
    fun readText(text: String?, observedAtEpochMillis: Long): SurgeScreenReading {
        val lines = text
            ?.take(MAX_SCAN_CHARS)
            ?.lines()
            .orEmpty()
            .map { it.replace(whitespace, " ").trim() }
            .filter { it.isNotEmpty() }
        return compose(lines.map { Label(it, null, null) }, observedAtEpochMillis)
    }

    // ---------------------------------------------------------------- collection

    private data class Label(val text: String, val bounds: ScreenBounds?, val className: String?)

    private data class Candidate(val min: Double, val max: Double?, val text: String)

    private data class GeometricReading(
        val inside: Boolean,
        val multiplier: Double?,
        val evidence: String,
    )

    private fun labelsOf(tree: ScreenNode?): List<Label> {
        tree ?: return emptyList()
        val out = ArrayList<Label>()
        val stack = ArrayDeque<ScreenNode>()
        stack.addLast(tree)
        var visited = 0
        while (stack.isNotEmpty() && visited < MAX_NODES) {
            val node = stack.removeLast()
            visited += 1
            val text = node.text?.replace(whitespace, " ")?.trim()
            val description = node.contentDescription?.replace(whitespace, " ")?.trim()
            val label = listOfNotNull(text, description)
                .filter { it.isNotEmpty() }
                .distinct()
                .joinToString(" · ")
            if (label.isNotEmpty()) out += Label(label, node.bounds, node.className)
            node.children.forEach(stack::addLast)
        }
        return out
    }

    // ------------------------------------------------------------------ compose

    private fun compose(labels: List<Label>, observedAtEpochMillis: Long): SurgeScreenReading {
        val candidates = labels.mapNotNull { label -> candidateOf(label.text)?.let { it to label } }
        val insideBanner = labels.firstNotNullOfOrNull { insideBanner(it.text) }
        val outsideBanner = labels.firstNotNullOfOrNull { outsideBanner(it.text) }
        val geometry = geometricReading(labels, candidates)

        var inside: Boolean? = null
        var source = SurgeEvidenceSource.NONE
        var evidence: String? = null

        when {
            insideBanner != null -> {
                inside = true
                source = SurgeEvidenceSource.IN_ZONE_INDICATOR
                evidence = insideBanner
            }
            outsideBanner != null -> {
                inside = false
                source = SurgeEvidenceSource.OUT_OF_ZONE_INDICATOR
                evidence = outsideBanner
            }
            geometry != null -> {
                inside = geometry.inside
                source = SurgeEvidenceSource.ZONE_GEOMETRY
                evidence = geometry.evidence
            }
        }

        var multiplierMin: Double? = null
        var multiplierMax: Double? = null
        var multiplierEvidence: String? = null

        if (geometry?.multiplier != null) {
            multiplierMin = geometry.multiplier
            multiplierEvidence = geometry.evidence
        } else if (candidates.isNotEmpty()) {
            val lows = candidates.map { it.first.min }
            val highs = candidates.mapNotNull { it.first.max } + lows
            val lowest = lows.min()
            multiplierMin = lowest
            multiplierMax = highs.max().takeIf { it > lowest }
            multiplierEvidence = candidates
                .map { it.first.text }
                .distinct()
                .take(3)
                .joinToString(" / ")
        }

        if (inside == null && multiplierMin != null) {
            source = SurgeEvidenceSource.MULTIPLIER_LABEL
        }

        val finalEvidence = (evidence ?: multiplierEvidence ?: NO_SURGE_LABEL).bounded()

        return SurgeScreenReading(
            multiplierMin = multiplierMin,
            multiplierMax = multiplierMax,
            insideSurgeZone = inside,
            evidence = finalEvidence,
            source = source,
            observedAtEpochMillis = observedAtEpochMillis,
        )
    }

    // -------------------------------------------------------------- multipliers

    /**
     * A multiplier is only believed when the screen marks it as one: an `x` on
     * either side, a range with a trailing `x`, or a surge word right before the
     * number. A bare decimal is a fare, a rating or a per-kilometer rate, and
     * never a multiplier.
     */
    private fun candidateOf(rawLabel: String): Candidate? {
        val label = normalizeDigits(rawLabel).take(MAX_SCAN_CHARS)

        rangeWithMultiplierMarker.find(label)?.let { match ->
            val low = number(match.groupValues[1])
            val high = number(match.groupValues[2])
            if (low != null && high != null && plausible(low) && plausible(high)) {
                return Candidate(minOf(low, high), maxOf(low, high), match.value.trim())
            }
        }

        for (pattern in singleValuePatterns) {
            val match = pattern.find(label) ?: continue
            val value = number(match.groupValues[1]) ?: continue
            if (!plausible(value)) continue
            if (followedByPriceOrUnit(label, match.range.last + 1)) continue
            return Candidate(value, null, match.value.trim())
        }

        return null
    }

    private fun plausible(value: Double): Boolean =
        value >= MIN_PLAUSIBLE_MULTIPLIER && value <= MAX_PLAUSIBLE_MULTIPLIER

    /** `1.3 ~ 1.6x`, `1.3-1.6x`, `1.3 – 1.6 x`, `1.3 الى 1.6x`. */
    private val rangeWithMultiplierMarker = Regex(
        """(\d{1,2}(?:[.,]\d{1,2})?)\s*(?:~|〜|～|≈|-|–|—|\bto\b|\bإلى\b|\bالى\b)\s*(\d{1,2}(?:[.,]\d{1,2})?)\s*[x×]""",
        RegexOption.IGNORE_CASE,
    )

    private val singleValuePatterns = listOf(
        // ×1.3 / x1.3, but not the X inside a product name such as "UberX".
        Regex("""(?<![A-Za-z])[x×]\s*(\d{1,2}(?:[.,]\d{1,2})?)(?!\d)""", RegexOption.IGNORE_CASE),
        // 1.3x / 1.3 x
        Regex("""(\d{1,2}(?:[.,]\d{1,2})?)\s*[x×](?![A-Za-z])""", RegexOption.IGNORE_CASE),
        // سيرج 1.4 / مضاعف 1.4 / surge 1.4
        Regex("""(?:سيرج|سِرج|surge|مضاعف|مضاعفة)\s*[:：]?\s*(\d{1,2}(?:[.,]\d{1,2})?)""", RegexOption.IGNORE_CASE),
        // 1.4 ضعف
        Regex("""(\d{1,2}(?:[.,]\d{1,2})?)\s*(?:أضعاف|اضعاف|ضعف)""", RegexOption.IGNORE_CASE),
    )

    private val priceOrUnitAfter = Regex(
        """^\s*(?:ج\.?\s*م|جنيه|EGP|LE|كم|كيلو|م\b|د\b|%|ساعة)""",
        RegexOption.IGNORE_CASE,
    )

    private fun followedByPriceOrUnit(label: String, fromIndex: Int): Boolean {
        if (fromIndex >= label.length) return false
        val tail = label.substring(fromIndex, minOf(label.length, fromIndex + 8))
        return priceOrUnitAfter.containsMatchIn(tail)
    }

    // ----------------------------------------------------------------- banners

    private val insideBannerPatterns = listOf(
        Regex("""(?:أنت|انت)\s+(?:داخل|في)\s+منطقة"""),
        Regex("""داخل\s+منطقة\s+(?:سيرج|زيادة|أسعار)"""),
        Regex("""منطقة\s+سيرج\s+(?:حواليك|حولك|حول المكان)"""),
        Regex("""(?:السيرج|سيرج)\s+مفعّل"""),
        Regex("""(?i)you\s+are\s+(?:in|inside)\s+a\s+surge"""),
        Regex("""(?i)surge\s+(?:zone\s+)?(?:applies|active|is\s+on)"""),
    )

    private val outsideBannerPatterns = listOf(
        Regex("""(?:أنت|انت)\s+خارج\s+منطقة"""),
        Regex("""خارج\s+منطقة\s+سيرج"""),
        Regex("""لا\s+يوجد\s+سيرج"""),
        Regex("""بدون\s+سيرج"""),
        Regex("""(?:السيرج|سيرج)\s+متوقف"""),
        Regex("""(?i)no\s+surge"""),
        Regex("""(?i)surge\s+(?:is\s+)?(?:off|not\s+active)"""),
    )

    private fun insideBanner(text: String): String? {
        val normalized = normalizeDigits(text)
        return insideBannerPatterns.firstOrNull { it.containsMatchIn(normalized) }?.let { text }
    }

    private fun outsideBanner(text: String): String? {
        val normalized = normalizeDigits(text)
        return outsideBannerPatterns.firstOrNull { it.containsMatchIn(normalized) }?.let { text }
    }

    // ---------------------------------------------------------------- geometry

    /**
     * Which surge area the driver stands in, when the tree can say it.
     *
     * A surge hexagon is approximated by the box the map reports for it, so a hit
     * is only claimed inside the inscribed circle: a corner of the box may sit
     * outside the true hexagon, and a wrong "inside" would overstate the fare.
     * Outside every box is a safe "outside"; the ring in between is left unknown.
     */
    private fun geometricReading(
        labels: List<Label>,
        candidates: List<Pair<Candidate, Label>>,
    ): GeometricReading? {
        val zones = candidates.mapNotNull { (candidate, label) ->
            val bounds = label.bounds?.takeIf { !it.isEmpty } ?: return@mapNotNull null
            candidate.min to (bounds to candidate.text)
        }
        if (zones.isEmpty()) return null

        val marker = labels.firstOrNull { isDriverMarker(it) }?.bounds?.takeIf { !it.isEmpty } ?: return null
        val x = marker.centerX
        val y = marker.centerY

        var certain: Pair<Double, String>? = null
        var borderline = false

        for ((multiplier, zone) in zones) {
            val (bounds, text) = zone
            if (!bounds.contains(x, y)) continue
            val radius = minOf(bounds.width, bounds.height) / 2.0
            val dx = x - bounds.centerX
            val dy = y - bounds.centerY
            val distance = kotlin.math.sqrt((dx * dx + dy * dy).toDouble())
            if (distance <= radius) {
                val current = certain
                if (current == null || multiplier > current.first) certain = multiplier to text
            } else {
                borderline = true
            }
        }

        certain?.let { return GeometricReading(inside = true, multiplier = it.first, evidence = it.second) }
        if (borderline) return null
        return GeometricReading(inside = false, multiplier = null, evidence = OUTSIDE_GEOMETRY)
    }

    /**
     * The driver's own position marker. "موقعي" on its own is excluded on purpose:
     * it is the recenter button on most map screens, and reading that button as the
     * driver would put him wherever the button sits.
     */
    private fun isDriverMarker(label: Label): Boolean {
        val className = label.className.orEmpty()
        if (className.contains("Button", ignoreCase = true)) return false
        return driverMarkerPatterns.any { it.containsMatchIn(label.text) }
    }

    private val driverMarkerPatterns = listOf(
        Regex("""(?:أنت|انت)\s+هنا"""),
        Regex("""موقعك\s+الحال(?:ي|ى)"""),
        Regex("""(?i)you\s+are\s+here"""),
        Regex("""(?i)(?:my|current)\s+location"""),
    )

    // ----------------------------------------------------------------- helpers

    private val whitespace = Regex("""\s+""")

    /** Arabic-Indic and Persian digits, and the Arabic decimal separators, to ASCII. */
    private fun normalizeDigits(raw: String): String {
        val out = StringBuilder(raw.length)
        for (char in raw) {
            out.append(
                when {
                    char in '٠'..'٩' -> '0' + (char - '٠')
                    char in '۰'..'۹' -> '0' + (char - '۰')
                    char == '٫' || char == '،' -> '.'
                    else -> char
                },
            )
        }
        return out.toString()
    }

    private fun number(raw: String): Double? =
        raw.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun String.bounded(): String =
        if (length <= MAX_EVIDENCE_CHARS) this else take(MAX_EVIDENCE_CHARS).trim() + "…"

    private const val NO_SURGE_LABEL = "مفيش لافتة سيرج على الشاشة"
    private const val OUTSIDE_GEOMETRY = "موقعك بره كل مناطق السيرج الظاهرة"
}

/** One node of a screen snapshot: only what the surge reader needs. */
data class ScreenNode(
    val text: String? = null,
    val contentDescription: String? = null,
    val className: String? = null,
    val bounds: ScreenBounds? = null,
    val children: List<ScreenNode> = emptyList(),
)

/** A pixel rectangle as the accessibility tree reports it, origin at the top-left. */
data class ScreenBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = left + width / 2
    val centerY: Int get() = top + height / 2
    val isEmpty: Boolean get() = width == 0 || height == 0

    fun contains(x: Int, y: Int): Boolean = x in left..right && y in top..bottom
}

/** Where the reading came from, strongest signal first. */
enum class SurgeEvidenceSource {
    /** The screen says in words that the driver is in a surge area. */
    IN_ZONE_INDICATOR,

    /** The screen says in words that there is no surge. */
    OUT_OF_ZONE_INDICATOR,

    /** The driver's marker sits inside a surge area's box. */
    ZONE_GEOMETRY,

    /** Only the multiplier label was found; position unknown. */
    MULTIPLIER_LABEL,

    /** Nothing on the screen looked like surge. */
    NONE,
}

/**
 * What the map screen said about surge.
 *
 * [multiplierMin] and [multiplierMax] are what the screen shows, never a value
 * the app inferred. [insideSurgeZone] is null when the tree carries no positional
 * signal: the caller must treat that as "unknown", not as "outside".
 */
data class SurgeScreenReading(
    val multiplierMin: Double?,
    val multiplierMax: Double? = null,
    val insideSurgeZone: Boolean? = null,
    val evidence: String,
    val source: SurgeEvidenceSource,
    val observedAtEpochMillis: Long,
) {
    val hasMultiplier: Boolean get() = multiplierMin != null

    /** True only for a multiplier above 1.0: `1.0x` means surge is off. */
    val isSurgeActive: Boolean get() = (multiplierMin ?: 0.0) > 1.0 + 1e-9

    /** A range is a legend over several areas, not this driver's own multiplier. */
    val isRange: Boolean
        get() {
            val low = multiplierMin ?: return false
            val high = multiplierMax ?: return false
            return high > low + 1e-9
        }
}
