package com.mosaabai.fleetcommander.shift

/**
 * Normalized offer facts supplied by the notification layer.
 *
 * The notification adapter must set a value only when its meaning is clear.
 * For example, a single ambiguous "distance" field must not be copied into
 * pickupDistanceKm or tripDistanceKm.
 */
enum class ShiftOfferProvider {
    UBER,
    DIDI,
    INDRIVE,
    OTHER
}

data class ShiftOfferCandidate(
    val offerId: String,
    val provider: ShiftOfferProvider,
    val receivedAtEpochMillis: Long,
    val fareEgp: SourcedValue<Double>,
    val fareBasis: SourcedValue<ShiftFareBasis>,
    val commissionPercent: SourcedValue<Double>,
    val pickupDistanceKm: SourcedValue<Double>,
    val tripDistanceKm: SourcedValue<Double>,
    val totalDurationMinutes: SourcedValue<Double>
)

/**
 * Current driver/vehicle inputs. These are kept separate from the offer so
 * notification parsing cannot silently overwrite the driver's own settings.
 */
data class ShiftOperatingContext(
    val emptyReturnDistanceKm: SourcedValue<Double>,
    val fuelConsumptionLitersPer100Km: SourcedValue<Double>,
    val fuelPriceEgpPerLiter: SourcedValue<Double>,
    val maintenanceCostEgpPerKm: SourcedValue<Double>,
    val otherCostEgp: SourcedValue<Double>,
    val minimumNetPerHourEgp: SourcedValue<Double>,
    val minimumNetPerKmEgp: SourcedValue<Double>
)

data class ShiftDecisionCard(
    val offerId: String,
    val provider: ShiftOfferProvider,
    val receivedAtEpochMillis: Long,
    val assessment: ShiftDecisionAssessment,
    /** A driver must always review the offer; this layer never accepts it. */
    val driverConfirmationRequired: Boolean = true,
    val actionLabelAr: String
)

class ShiftDecisionCoordinator(
    private val engine: ShiftDecisionEngine = ShiftDecisionEngine()
) {
    fun evaluate(
        offer: ShiftOfferCandidate,
        operatingContext: ShiftOperatingContext
    ): ShiftDecisionCard {
        val metadataErrors = buildList {
            if (offer.offerId.isBlank()) add("offerId")
            if (offer.receivedAtEpochMillis <= 0L) add("receivedAtEpochMillis")
        }

        val assessment = if (metadataErrors.isNotEmpty()) {
            ShiftDecisionAssessment(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                invalidFields = metadataErrors
            )
        } else {
            engine.assess(
                ShiftDecisionInput(
                    fareEgp = offer.fareEgp,
                    fareBasis = offer.fareBasis,
                    commissionPercent = offer.commissionPercent,
                    pickupDistanceKm = offer.pickupDistanceKm,
                    tripDistanceKm = offer.tripDistanceKm,
                    emptyReturnDistanceKm = operatingContext.emptyReturnDistanceKm,
                    totalDurationMinutes = offer.totalDurationMinutes,
                    fuelConsumptionLitersPer100Km =
                        operatingContext.fuelConsumptionLitersPer100Km,
                    fuelPriceEgpPerLiter = operatingContext.fuelPriceEgpPerLiter,
                    maintenanceCostEgpPerKm = operatingContext.maintenanceCostEgpPerKm,
                    otherCostEgp = operatingContext.otherCostEgp,
                    minimumNetPerHourEgp = operatingContext.minimumNetPerHourEgp,
                    minimumNetPerKmEgp = operatingContext.minimumNetPerKmEgp
                )
            )
        }

        return ShiftDecisionCard(
            offerId = offer.offerId,
            provider = offer.provider,
            receivedAtEpochMillis = offer.receivedAtEpochMillis,
            assessment = assessment,
            driverConfirmationRequired = true,
            actionLabelAr = assessment.recommendation.toArabicActionLabel()
        )
    }

    private fun ShiftRecommendation.toArabicActionLabel(): String = when (this) {
        ShiftRecommendation.ACCEPT -> "اقبل بعد مراجعة التفاصيل"
        ShiftRecommendation.WAIT -> "انتظر"
        ShiftRecommendation.SKIP -> "سيب"
        ShiftRecommendation.NEEDS_DATA -> "استكمل البيانات"
        ShiftRecommendation.INVALID_INPUT -> "راجع البيانات"
    }
}
