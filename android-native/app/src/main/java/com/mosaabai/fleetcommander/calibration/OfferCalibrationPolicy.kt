package com.mosaabai.fleetcommander.calibration

import com.mosaabai.fleetcommander.core.LocalizedDecimalInput
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.OfferVerdictCard
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import java.util.Locale
import java.util.UUID

/** A value the driver typed that passed validation, in the form the offer needs. */
sealed class OfferCorrectionValue {
    data class Amount(val value: Double) : OfferCorrectionValue()
    data class Amounts(val values: List<Double>) : OfferCorrectionValue()
    data class System(val system: RideProviderSystem) : OfferCorrectionValue()
}

sealed class OfferCorrectionParse {
    data class Ok(val value: OfferCorrectionValue, val normalizedText: String) : OfferCorrectionParse()
    data class Invalid(val messageArabic: String) : OfferCorrectionParse()
}

/**
 * What the screen shows after the driver's edits: the offer as it now reads,
 * the corrections that were accepted, and the ones that were rejected with a
 * reason in his own words.
 */
data class OfferCorrectionOutcome(
    val offer: RideOfferEvent,
    val accepted: Map<OfferField, OfferFieldCorrection>,
    val normalized: Map<OfferField, String>,
    val problems: Map<OfferField, String>,
) {
    val hasCorrections: Boolean get() = accepted.isNotEmpty()
    val isFullyApplied: Boolean get() = problems.isEmpty()
}

/**
 * Turns a typed correction into a value the offer can hold, and rebuilds the
 * offer without touching the parser: the parsed offer is copied, never edited.
 *
 * Every rule here is about the driver's own input, so the numbers he types in
 * Arabic-Indic digits or with an Arabic decimal mark are accepted the same way
 * the rest of the app accepts them.
 */
object OfferCalibrationPolicy {

    private const val MAX_AMOUNT_EGP = 100_000.0
    private const val MAX_DISTANCE_KM = 1_000.0
    private const val MAX_MINUTES = 1_440.0
    private const val MAX_COMMISSION_PERCENT = 60.0
    private const val MAX_BIDS = 6

    fun parse(field: OfferField, typedText: String): OfferCorrectionParse {
        val trimmed = typedText.trim()
        if (trimmed.isEmpty()) {
            return OfferCorrectionParse.Invalid("اكتب القيمة الصح، أو ارجع للقراءة الأصلية.")
        }
        return when (field.kind) {
            OfferFieldKind.AMOUNT -> number(trimmed, 0.0, MAX_AMOUNT_EGP, exclusiveZero = true, label = "السعر")
                ?.let { OfferCorrectionParse.Ok(OfferCorrectionValue.Amount(it), format(it)) }
                ?: OfferCorrectionParse.Invalid("السعر لازم يكون رقم أكبر من صفر.")

            OfferFieldKind.DISTANCE -> number(trimmed, 0.0, MAX_DISTANCE_KM)
                ?.let { OfferCorrectionParse.Ok(OfferCorrectionValue.Amount(it), format(it)) }
                ?: OfferCorrectionParse.Invalid("المسافة لازم تكون رقم من 0 إلى ${format(MAX_DISTANCE_KM)} كم.")

            OfferFieldKind.MINUTES -> number(trimmed, 0.0, MAX_MINUTES)
                ?.let { OfferCorrectionParse.Ok(OfferCorrectionValue.Amount(it), format(it)) }
                ?: OfferCorrectionParse.Invalid("الدقايق لازم تكون رقم من 0 إلى ${format(MAX_MINUTES)}.")

            OfferFieldKind.PERCENT -> number(trimmed, 0.0, MAX_COMMISSION_PERCENT)
                ?.let { OfferCorrectionParse.Ok(OfferCorrectionValue.Amount(it), format(it)) }
                ?: OfferCorrectionParse.Invalid("العمولة لازم تكون نسبة من 0 إلى ${format(MAX_COMMISSION_PERCENT)}%.")

            OfferFieldKind.AMOUNT_LIST -> {
                val parts = trimmed.split(',', '،', '·', '/').map(String::trim).filter(String::isNotEmpty)
                val values = parts.mapNotNull { LocalizedDecimalInput.parse(it) }
                when {
                    parts.isEmpty() || values.size != parts.size ->
                        OfferCorrectionParse.Invalid("اكتب المزايدات أرقام مفصولة بفاصلة، مثال: 217, 225, 239.")
                    values.size > MAX_BIDS ->
                        OfferCorrectionParse.Invalid("أقصى $MAX_BIDS مزايدات في العرض الواحد.")
                    values.any { it <= 0.0 || it > MAX_AMOUNT_EGP } ->
                        OfferCorrectionParse.Invalid("كل مزايدة لازم تكون رقم أكبر من صفر.")
                    else -> OfferCorrectionParse.Ok(
                        OfferCorrectionValue.Amounts(values),
                        values.joinToString(", ", transform = ::format),
                    )
                }
            }

            OfferFieldKind.SYSTEM -> systemFrom(trimmed)
                ?.let { OfferCorrectionParse.Ok(OfferCorrectionValue.System(it), it.arabicName) }
                ?: OfferCorrectionParse.Invalid("اكتب اسم النظام: أوبر، ديدي، واصلني، أو فلكس.")
        }
    }

    /**
     * Rebuilds the offer from the parsed one plus the accepted corrections. The
     * parsed values stay for every field the driver did not touch, and a value
     * that fails validation is dropped instead of guessed.
     */
    fun apply(
        offer: RideOfferEvent,
        corrections: Map<OfferField, OfferFieldCorrection>,
    ): OfferCorrectionOutcome {
        var corrected = offer
        val accepted = LinkedHashMap<OfferField, OfferFieldCorrection>()
        val normalized = LinkedHashMap<OfferField, String>()
        val problems = LinkedHashMap<OfferField, String>()

        OfferField.entries.forEach { field ->
            val correction = corrections[field] ?: return@forEach
            when (val parsed = parse(field, correction.typedText)) {
                is OfferCorrectionParse.Invalid -> problems[field] = parsed.messageArabic
                is OfferCorrectionParse.Ok -> {
                    corrected = when (val value = parsed.value) {
                        is OfferCorrectionValue.Amount -> applyAmount(corrected, field, value.value)
                        is OfferCorrectionValue.Amounts -> corrected.copy(bidOptionsEgp = value.values)
                        is OfferCorrectionValue.System -> corrected.copy(system = value.system)
                    }
                    accepted[field] = correction
                    normalized[field] = parsed.normalizedText
                }
            }
        }
        return OfferCorrectionOutcome(corrected, accepted, normalized, problems)
    }

    /** The card the driver reads for the offer as it now stands. */
    fun card(offer: RideOfferEvent, context: LiveVerdictContext): OfferVerdictCard =
        OfferVerdictFormatter.format(LiveOfferVerdictEngine.evaluate(offer, context), offer.id)

    /** One line for the sample record: what he reads on the card, without its long reason. */
    fun verdictLine(card: OfferVerdictCard?): String =
        if (card == null) NO_VERDICT_LINE else "${card.headlineArabic} · ${card.numbersArabic}"

    fun sample(
        original: RideOfferEvent,
        snapshot: OfferReadSnapshot,
        outcome: OfferCorrectionOutcome,
        verdictBeforeArabic: String,
        verdictAfterArabic: String,
        savedAtEpochMillis: Long,
    ): OfferCalibrationSample = OfferCalibrationSample(
        sampleId = "cal-" + UUID.randomUUID().toString().take(8),
        offerId = original.id,
        providerName = original.provider.displayName,
        systemBefore = original.system,
        systemAfter = outcome.offer.system,
        offerReceivedAtEpochMillis = original.receivedAtEpochMillis,
        savedAtEpochMillis = savedAtEpochMillis,
        snapshot = snapshot,
        corrections = OfferField.entries.mapNotNull { outcome.accepted[it] },
        correctedValues = OfferField.entries.associateWith { field ->
            outcome.normalized[field] ?: snapshot.valueText(field)
        },
        verdictBeforeArabic = verdictBeforeArabic,
        verdictAfterArabic = verdictAfterArabic,
    )

    private fun applyAmount(offer: RideOfferEvent, field: OfferField, value: Double): RideOfferEvent =
        when (field) {
            OfferField.FARE -> offer.copy(fareAmount = value)
            OfferField.PICKUP_DISTANCE_KM -> offer.copy(pickupDistanceKm = value)
            OfferField.PICKUP_ETA_MINUTES -> offer.copy(pickupEtaMinutes = value)
            OfferField.TRIP_DISTANCE_KM -> offer.copy(
                tripDistanceKm = value,
                // The legacy single-distance field follows the paid leg, never the pickup leg.
                distanceKm = if (offer.distanceMeaning == RideDistanceMeaning.TO_PICKUP) {
                    offer.distanceKm
                } else {
                    value
                },
                distanceMeaning = if (offer.distanceMeaning == RideDistanceMeaning.TO_PICKUP) {
                    RideDistanceMeaning.TO_PICKUP
                } else {
                    RideDistanceMeaning.TRIP
                },
            )
            OfferField.TRIP_DURATION_MINUTES -> offer.copy(tripDurationMinutes = value)
            OfferField.COMMISSION_PERCENT -> offer.copy(commissionPercentOnScreen = value)
            OfferField.SYSTEM, OfferField.BID_OPTIONS -> offer
        }

    private fun number(
        raw: String,
        min: Double,
        max: Double,
        exclusiveZero: Boolean = false,
        label: String = "",
    ): Double? {
        val value = LocalizedDecimalInput.parse(stripUnits(raw)) ?: return null
        if (!value.isFinite()) return null
        if (exclusiveZero && value <= 0.0) return null
        if (value < min || value > max) return null
        return value
    }

    /** The driver may type the unit along with the number; it is dropped, not treated as text. */
    private fun stripUnits(raw: String): String = raw
        .replace("ج.م", " ")
        .replace("جنيه", " ")
        .replace("كم", " ")
        .replace("كيلو", " ")
        .replace("دقيقة", " ")
        .replace("دقايق", " ")
        .replace("د", " ")
        .replace("%", " ")
        .trim()

    private fun systemFrom(raw: String): RideProviderSystem? {
        val key = raw.trim().lowercase(Locale.ROOT)
        return RideProviderSystem.entries.firstOrNull { system ->
            system != RideProviderSystem.UNKNOWN &&
                (system.name.lowercase(Locale.ROOT) == key ||
                    system.englishName.lowercase(Locale.ROOT) == key ||
                    system.arabicName == raw.trim())
        }
    }

    private fun format(value: Double): String {
        val text = String.format(Locale.US, "%.2f", value)
        return if (text.endsWith(".00")) text.dropLast(3) else text.trimEnd('0').trimEnd('.')
    }

    const val NO_VERDICT_LINE = "من غير حكم"
}
