package com.mosaabai.fleetcommander.calibration

import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import java.util.Locale

/** How a field is edited: a number, a list of numbers, or a named system. */
enum class OfferFieldKind {
    AMOUNT,
    DISTANCE,
    MINUTES,
    PERCENT,
    AMOUNT_LIST,
    SYSTEM,
}

/**
 * Every value the screen reader takes off an offer card, so the driver can see
 * what the app read before he trusts the verdict on it.
 *
 * The order here is the order the screen shows: money first, then the legs,
 * then the platform facts.
 */
enum class OfferField(
    val arabicLabel: String,
    val unitArabic: String?,
    val kind: OfferFieldKind,
) {
    FARE("السعر", "ج.م", OfferFieldKind.AMOUNT),
    PICKUP_DISTANCE_KM("مسافة الاستلام", "كم", OfferFieldKind.DISTANCE),
    PICKUP_ETA_MINUTES("دقايق الاستلام", "دقيقة", OfferFieldKind.MINUTES),
    TRIP_DISTANCE_KM("مسافة الرحلة", "كم", OfferFieldKind.DISTANCE),
    TRIP_DURATION_MINUTES("دقايق الرحلة", "دقيقة", OfferFieldKind.MINUTES),
    COMMISSION_PERCENT("العمولة", "%", OfferFieldKind.PERCENT),
    SYSTEM("النظام", null, OfferFieldKind.SYSTEM),
    BID_OPTIONS("المزايدات", "ج.م", OfferFieldKind.AMOUNT_LIST),
}

/** One field as the parser read it, already formatted for the screen. */
data class OfferFieldReading(
    val field: OfferField,
    val valueText: String,
    val isPresent: Boolean,
)

/**
 * What one offer looked like the moment it was read. Only structured fields are
 * kept: the notification title and body are never copied into a sample.
 */
data class OfferReadSnapshot(
    val offerId: String,
    val offerReceivedAtEpochMillis: Long,
    val parseStatus: RideOfferParseStatus,
    val system: RideProviderSystem,
    val readings: List<OfferFieldReading>,
) {
    fun reading(field: OfferField): OfferFieldReading =
        readings.firstOrNull { it.field == field } ?: OfferFieldReading(field, MISSING_TEXT, false)

    fun valueText(field: OfferField): String = reading(field).valueText

    companion object {
        const val MISSING_TEXT = "—"
    }
}

/** Builds the field-by-field view of a parsed offer. Nothing is inferred here. */
object OfferReadSnapshotFactory {

    fun from(offer: RideOfferEvent): OfferReadSnapshot = OfferReadSnapshot(
        offerId = offer.id,
        offerReceivedAtEpochMillis = offer.receivedAtEpochMillis,
        parseStatus = offer.parseStatus,
        system = offer.system,
        readings = listOf(
            reading(OfferField.FARE, offer.fareAmount),
            reading(OfferField.PICKUP_DISTANCE_KM, offer.pickupDistanceKm),
            reading(OfferField.PICKUP_ETA_MINUTES, offer.pickupEtaMinutes),
            reading(OfferField.TRIP_DISTANCE_KM, offer.tripDistanceKm),
            reading(OfferField.TRIP_DURATION_MINUTES, offer.tripDurationMinutes),
            reading(OfferField.COMMISSION_PERCENT, offer.commissionPercentOnScreen),
            OfferFieldReading(
                field = OfferField.SYSTEM,
                valueText = offer.system.arabicName,
                isPresent = offer.system != RideProviderSystem.UNKNOWN,
            ),
            OfferFieldReading(
                field = OfferField.BID_OPTIONS,
                valueText = if (offer.bidOptionsEgp.isEmpty()) {
                    OfferReadSnapshot.MISSING_TEXT
                } else {
                    offer.bidOptionsEgp.joinToString(" · ", transform = ::formatNumber)
                },
                isPresent = offer.bidOptionsEgp.isNotEmpty(),
            ),
        ),
    )

    private fun reading(field: OfferField, value: Double?): OfferFieldReading =
        OfferFieldReading(
            field = field,
            valueText = value?.let(::formatNumber) ?: OfferReadSnapshot.MISSING_TEXT,
            isPresent = value != null,
        )
}

/** One value the driver retyped, kept exactly as he typed it. */
data class OfferFieldCorrection(
    val field: OfferField,
    val typedText: String,
)

/**
 * A correction kept as a reference sample: what the parser read, what the
 * driver says is true, and the verdict on both sides of the fix. The next
 * parser change is judged against these instead of against memory.
 */
data class OfferCalibrationSample(
    val sampleId: String,
    val offerId: String,
    val providerName: String,
    val systemBefore: RideProviderSystem,
    val systemAfter: RideProviderSystem,
    val offerReceivedAtEpochMillis: Long,
    val savedAtEpochMillis: Long,
    val snapshot: OfferReadSnapshot,
    val corrections: List<OfferFieldCorrection>,
    val correctedValues: Map<OfferField, String>,
    val verdictBeforeArabic: String,
    val verdictAfterArabic: String,
) {
    /**
     * One stable line per sample for a parser corpus. No screen text, only the
     * fields the parser produces and the values the driver corrected.
     */
    fun referenceLine(): String = buildString {
        append(REFERENCE_VERSION).append('|')
        append(sampleId).append('|')
        append(offerId).append('|')
        append(systemAfter.name).append('|')
        append(correctedValues[OfferField.FARE] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.PICKUP_DISTANCE_KM] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.PICKUP_ETA_MINUTES] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.TRIP_DISTANCE_KM] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.TRIP_DURATION_MINUTES] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.COMMISSION_PERCENT] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(correctedValues[OfferField.BID_OPTIONS] ?: OfferReadSnapshot.MISSING_TEXT).append('|')
        append(corrections.joinToString(",") { "${it.field.name}=${it.typedText}" })
    }

    companion object {
        const val REFERENCE_VERSION = "offer-calibration-v1"
    }
}

internal fun formatNumber(value: Double): String {
    if (!value.isFinite()) return OfferReadSnapshot.MISSING_TEXT
    val text = String.format(Locale.US, "%.2f", value)
    return if (text.endsWith(".00")) text.dropLast(3) else text.trimEnd('0').trimEnd('.')
}
