package com.mosaabai.fleetcommander.shift

/**
 * Semantic meaning of a distance extracted from a ride-offer notification.
 * UNKNOWN is intentionally not mapped to either leg of the trip.
 */
enum class OfferDistanceMeaning {
    PICKUP_APPROACH,
    PAID_TRIP,
    UNKNOWN
}

/**
 * Narrow adapter contract for NotificationListenerService / parser output.
 *
 * The Android notification parser should populate a value only when it can
 * identify that value unambiguously. This model deliberately does not depend
 * on the parser's concrete implementation or Android classes.
 */
data class NotificationRideOfferFacts(
    val offerId: SourcedValue<String>,
    val fareEgp: SourcedValue<Double>,
    val singleDistanceKm: SourcedValue<Double>,
    val distanceMeaning: SourcedValue<OfferDistanceMeaning>,
    val estimatedDurationMinutes: SourcedValue<Double>,
    /** Approach leg, read from the card; null when the card does not show it. */
    val pickupEtaMinutes: SourcedValue<Double> = SourcedValue(null, null),
    val pickupDistanceKm: SourcedValue<Double> = SourcedValue(null, null),
    val tripDistanceKm: SourcedValue<Double> = SourcedValue(null, null),
)

/**
 * User-entered values and locally saved vehicle settings.
 * The caller is responsible for assigning the correct source to every value.
 */
data class ShiftOperationalFacts(
    val fareManualOverrideEgp: SourcedValue<Double>,
    val fareBasis: SourcedValue<ShiftFareBasis>,
    val commissionPercent: SourcedValue<Double>,
    val pickupDistanceManualKm: SourcedValue<Double>,
    val tripDistanceManualKm: SourcedValue<Double>,
    val emptyReturnDistanceKm: SourcedValue<Double>,
    val emptyReturnDurationMinutes: SourcedValue<Double>,
    val durationManualMinutes: SourcedValue<Double>,
    val fuelConsumptionLitersPer100Km: SourcedValue<Double>,
    val fuelPriceEgpPerLiter: SourcedValue<Double>,
    val maintenanceCostEgpPerKm: SourcedValue<Double>,
    val otherCostEgp: SourcedValue<Double>,
    val minimumNetPerHourEgp: SourcedValue<Double>,
    val minimumNetPerKmEgp: SourcedValue<Double>,
    val blendedFuelCostEgpPerKm: SourcedValue<Double> = SourcedValue(null, null),
    val allocatedRentalCostEgp: SourcedValue<Double> = SourcedValue(0.0, ShiftInputSource.DERIVED),
    val pickupApproachDurationMinutes: SourcedValue<Double> = SourcedValue(null, null),
)

/**
 * Presentation-safe output for the live-shift screen.
 * It contains a recommendation only; it never triggers a ride action.
 */
data class ShiftDecisionCard(
    val offerId: String?,
    val recommendation: ShiftRecommendation,
    val headlineArabic: String,
    val explanationArabic: String,
    val netEgp: Double?,
    val netPerHourEgp: Double?,
    val netPerKmEgp: Double?,
    val totalDistanceKm: Double?,
    val fuelCostEgp: Double? = null,
    val rentalCostEgp: Double? = null,
    val missingFields: List<String>,
    val invalidFields: List<String>,
    val provenance: Map<String, ShiftInputSource>,
    val requiresDriverConfirmation: Boolean = true,
    val automaticRideActionPerformed: Boolean = false
)

class ShiftDecisionCoordinator(
    private val engine: ShiftDecisionEngine = ShiftDecisionEngine()
) {

    fun evaluate(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts
    ): ShiftDecisionCard {
        val input = resolveInput(notification, operations)
        return assess(notification, operations, input).toCard(notification.offerId.value)
    }

    /**
     * Captures a replayable decision snapshot only when the deterministic assessment is
     * complete. Optional zone metadata is the coarse H3 cell at offer time, never coordinates.
     */
    fun captureSnapshot(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts,
        provider: String,
        capturedAtEpochMillis: Long,
        zoneId: String? = null,
        waitBeforeRideMinutes: Double? = null,
    ): com.mosaabai.fleetcommander.operations.RideDecisionSnapshot? {
        val input = resolveInput(notification, operations)
        val assessment = assess(notification, operations, input)
        if (assessment.status != ShiftDecisionStatus.READY ||
            assessment.recommendation !in setOf(
                ShiftRecommendation.ACCEPT, ShiftRecommendation.WAIT, ShiftRecommendation.SKIP
            )
        ) return null
        return com.mosaabai.fleetcommander.operations.RideDecisionSnapshot.capture(
            offerId = notification.offerId.value ?: return null,
            provider = provider,
            capturedAtEpochMillis = capturedAtEpochMillis,
            input = input,
            assessment = assessment,
            zoneId = zoneId,
            waitBeforeRideMinutes = waitBeforeRideMinutes,
        )
    }

    private fun assess(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts,
        input: ShiftDecisionInput,
    ): ShiftDecisionAssessment {
        val assessment = engine.assess(input)
        val rideDuration = preferExplicit(
            operations.durationManualMinutes,
            notification.estimatedDurationMinutes
        )
        val returnDuration = operations.emptyReturnDurationMinutes
        val pickupDuration = resolvePickupDuration(operations, notification)

        val missingDurationFields = buildList {
            if (pickupDuration.value == null || pickupDuration.source == null) {
                add("pickupApproachDurationMinutes")
            }
            if (rideDuration.value == null || rideDuration.source == null) add("rideDurationMinutes")
            if (returnDuration.value == null || returnDuration.source == null) {
                add("emptyReturnDurationMinutes")
            }
        }
        val invalidDurationFields = buildList {
            pickupDuration.value?.let {
                if (!it.isFinite() || it < 0.0) add("pickupApproachDurationMinutes")
            }
            rideDuration.value?.let {
                if (!it.isFinite() || it <= 0.0) add("rideDurationMinutes")
            }
            returnDuration.value?.let {
                if (!it.isFinite() || it < 0.0) add("emptyReturnDurationMinutes")
            }
        }

        val missing = (assessment.missingFields - "totalDurationMinutes") +
            missingDurationFields
        val baseInvalid = if (invalidDurationFields.isNotEmpty()) {
            assessment.invalidFields - "totalDurationMinutes"
        } else {
            assessment.invalidFields
        }
        val invalid = baseInvalid + invalidDurationFields
        val durationProvenance = buildMap<String, ShiftInputSource> {
            pickupDuration.source?.let { put("pickupApproachDurationMinutes", it) }
            rideDuration.source?.let { put("rideDurationMinutes", it) }
            returnDuration.source?.let { put("emptyReturnDurationMinutes", it) }
        }
        val enriched = assessment.copy(
            missingFields = missing.distinct(),
            invalidFields = invalid.distinct(),
            provenance = assessment.provenance + durationProvenance,
        )

        return when {
            missing.isNotEmpty() -> enriched.copy(
                status = ShiftDecisionStatus.NEEDS_DATA,
                recommendation = ShiftRecommendation.NEEDS_DATA,
                driverPayoutEgp = null,
                operatingCostEgp = null,
                netEgp = null,
                totalDistanceKm = null,
                netPerHourEgp = null,
                netPerKmEgp = null,
            )
            invalid.isNotEmpty() -> enriched.copy(
                status = ShiftDecisionStatus.INVALID_INPUT,
                recommendation = ShiftRecommendation.INVALID_INPUT,
                driverPayoutEgp = null,
                operatingCostEgp = null,
                netEgp = null,
                totalDistanceKm = null,
                netPerHourEgp = null,
                netPerKmEgp = null,
            )
            else -> enriched
        }
    }

    private fun resolveInput(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts,
    ): ShiftDecisionInput {
        val fare = preferExplicit(
            operations.fareManualOverrideEgp,
            notification.fareEgp
        )
        val pickupFromNotification = preferExplicit(
            notification.pickupDistanceKm,
            notificationDistanceFor(notification, OfferDistanceMeaning.PICKUP_APPROACH),
        )
        val tripFromNotification = preferExplicit(
            notification.tripDistanceKm,
            notificationDistanceFor(notification, OfferDistanceMeaning.PAID_TRIP),
        )
        val duration = preferExplicit(
            operations.durationManualMinutes,
            notification.estimatedDurationMinutes
        )
        val returnDuration = operations.emptyReturnDurationMinutes
        // The card shows «استلام ٤ د»; without this line that minute count never
        // reached the total, so a complete offer still came back as missing data.
        val pickupDuration = resolvePickupDuration(operations, notification)
        val totalDuration: SourcedValue<Double> = if (
            pickupDuration.value != null && pickupDuration.source != null &&
            duration.value != null && duration.source != null &&
            returnDuration.value != null && returnDuration.source != null
        ) {
            SourcedValue(
                pickupDuration.value + duration.value + returnDuration.value,
                ShiftInputSource.DERIVED,
            )
        } else {
            SourcedValue(null, null)
        }
        return ShiftDecisionInput(
            fareEgp = fare,
            fareBasis = operations.fareBasis,
            commissionPercent = operations.commissionPercent,
            pickupDistanceKm = preferExplicit(operations.pickupDistanceManualKm, pickupFromNotification),
            tripDistanceKm = preferExplicit(operations.tripDistanceManualKm, tripFromNotification),
            emptyReturnDistanceKm = operations.emptyReturnDistanceKm,
            totalDurationMinutes = totalDuration,
            fuelConsumptionLitersPer100Km = operations.fuelConsumptionLitersPer100Km,
            fuelPriceEgpPerLiter = operations.fuelPriceEgpPerLiter,
            maintenanceCostEgpPerKm = operations.maintenanceCostEgpPerKm,
            otherCostEgp = operations.otherCostEgp,
            minimumNetPerHourEgp = operations.minimumNetPerHourEgp,
            minimumNetPerKmEgp = operations.minimumNetPerKmEgp,
            blendedFuelCostEgpPerKm = operations.blendedFuelCostEgpPerKm,
            allocatedRentalCostEgp = operations.allocatedRentalCostEgp,
        )
    }

    private fun notificationDistanceFor(
        notification: NotificationRideOfferFacts,
        expectedMeaning: OfferDistanceMeaning
    ): SourcedValue<Double> {
        val meaning = notification.distanceMeaning
        if (meaning.value != expectedMeaning || meaning.source == null) {
            return SourcedValue(null, null)
        }

        val distance = notification.singleDistanceKm
        if (distance.value == null || distance.source == null) {
            return SourcedValue(null, null)
        }

        return distance
    }

    /**
     * Pickup minutes, in the order the captain expects them: what he typed, then
     * what the offer card showed («استلام ٤ د»), then a distance-based estimate at
     * a declared city speed that is marked DERIVED so it never passes as measured.
     */
    private fun resolvePickupDuration(
        operations: ShiftOperationalFacts,
        notification: NotificationRideOfferFacts,
    ): SourcedValue<Double> {
        val explicit = preferExplicit(operations.pickupApproachDurationMinutes, notification.pickupEtaMinutes)
        if (explicit.value != null && explicit.source != null) return explicit
        val distance = preferExplicit(
            operations.pickupDistanceManualKm,
            preferExplicit(notification.pickupDistanceKm, notificationDistanceFor(notification, OfferDistanceMeaning.PICKUP_APPROACH)),
        )
        val km = distance.value
        if (km == null || distance.source == null || !km.isFinite() || km < 0.0) return explicit
        return SourcedValue(km / CITY_APPROACH_KM_PER_HOUR * 60.0, ShiftInputSource.DERIVED)
    }

    /**
     * A partially supplied manual override is not silently replaced by a
     * notification value. It is forwarded to validation and therefore fails
     * closed instead of concealing an incomplete override.
     */
    private fun <T> preferExplicit(
        override: SourcedValue<T>,
        fallback: SourcedValue<T>
    ): SourcedValue<T> {
        return if (override.value != null || override.source != null) override else fallback
    }

    private fun ShiftDecisionAssessment.toCard(offerId: String?): ShiftDecisionCard {
        val headline = when (recommendation) {
            ShiftRecommendation.ACCEPT -> "اقبل"
            ShiftRecommendation.WAIT -> "انتظر"
            ShiftRecommendation.SKIP -> "سيب"
            ShiftRecommendation.NEEDS_DATA -> "بيانات ناقصة"
            ShiftRecommendation.INVALID_INPUT -> "بيانات غير صالحة"
        }

        val explanation = when (recommendation) {
            ShiftRecommendation.ACCEPT ->
                "التقدير تجاوز هدفي صافي الربح لكل ساعة ولكل كيلومتر. راجع تفاصيل الرحلة قبل اتخاذ القرار."
            ShiftRecommendation.WAIT ->
                "الربح التقديري موجب، لكنه لم يحقق أحد هدفي الربحية على الأقل. انتظر عرضًا أفضل أو راجع المدخلات."
            ShiftRecommendation.SKIP ->
                "التكاليف التقديرية تساوي الدخل أو تتجاوزه؛ لا تحقق الرحلة ربحًا صافيًا موجبًا."
            ShiftRecommendation.NEEDS_DATA ->
                "لا يمكن إصدار توصية موثوقة قبل استكمال البيانات المطلوبة."
            ShiftRecommendation.INVALID_INPUT ->
                "توجد قيمة خارج النطاق المسموح؛ صحح المدخلات قبل إعادة التقييم."
        }

        return ShiftDecisionCard(
            offerId = offerId,
            recommendation = recommendation,
            headlineArabic = headline,
            explanationArabic = explanation,
            netEgp = netEgp,
            netPerHourEgp = netPerHourEgp,
            netPerKmEgp = netPerKmEgp,
            totalDistanceKm = totalDistanceKm,
            fuelCostEgp = fuelCostEgp,
            rentalCostEgp = rentalCostEgp,
            missingFields = missingFields,
            invalidFields = invalidFields,
            provenance = provenance
        )
    }

    private companion object {
        /** Declared, not measured: how fast a captain actually crosses the city to a pickup. */
        const val CITY_APPROACH_KM_PER_HOUR = 18.0
    }
}
