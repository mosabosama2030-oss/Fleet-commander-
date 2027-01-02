package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import com.mosaabai.fleetcommander.economics.UnifiedEconomicsStatus
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsEngine
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsInput
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import java.util.Locale

/**
 * Where the commission percentage came from. The DiDi family prints 8% on its
 * single-offer card; the list cards do not print it, so the published platform
 * rate applies there and the card says which one it used.
 */
enum class CommissionSource {
    ON_SCREEN,
    PLATFORM_RATE,
    NOT_APPLICABLE,
}

enum class LiveVerdictAction {
    ACCEPT,
    WAIT,
    SKIP,
    NEEDS_DATA,
}

/**
 * What the driver configured once and what the shift has left.
 *
 * The targets are net figures after fuel and wear; the rental share of the
 * shift goal belongs in [targetNetPerHourEgp] because rent is paid by time,
 * not by trip. Nothing here is inferred: a missing value blocks the verdict
 * instead of being filled with a default.
 */
data class LiveVerdictContext(
    val blendedFuelCostEgpPerKm: Double?,
    val maintenanceCostEgpPerKm: Double?,
    val otherCostEgp: Double? = 0.0,
    val targetNetPerHourEgp: Double?,
    val targetNetPerKmEgp: Double?,
    val platformCommissionPercent: Double = DEFAULT_DIDI_COMMISSION_PERCENT,
    val remainingShiftMinutes: Double? = null,
    val remainingShiftKilometers: Double? = null,
    val shiftTotalMinutes: Double = 480.0,
    val shiftTotalKilometers: Double = 200.0,
    val bonuses: List<PlatformBonus> = emptyList(),
    val surge: SurgeContext? = null,
    val serviceClass: String? = null,
    val minuteOfDay: Int? = null,
    val tripsDoneInShift: Int? = null,
) {
    companion object {
        /** The DiDi family's published rate, confirmed by the driver from his own screen. */
        const val DEFAULT_DIDI_COMMISSION_PERCENT = 8.0
    }
}

data class LiveOfferVerdict(
    val action: LiveVerdictAction,
    val headlineArabic: String,
    val reasonArabic: String,
    val netEgp: Double? = null,
    val netPerHourEgp: Double? = null,
    val netPerKmEgp: Double? = null,
    val totalDistanceKm: Double? = null,
    val totalMinutes: Double? = null,
    val commissionPercentUsed: Double? = null,
    val commissionSource: CommissionSource = CommissionSource.NOT_APPLICABLE,
    val kilometerVeto: Boolean = false,
    val distanceSharePercent: Double? = null,
    val timeSharePercent: Double? = null,
    val suggestedBidEgp: Double? = null,
    val missingInputs: List<String> = emptyList(),
    val appliedBonusEgp: Double = 0.0,
    val bonusLabelsArabic: List<String> = emptyList(),
    val surgeNoteArabic: String? = null,
)

/**
 * Turns one parsed offer into an accept/skip verdict with no driver input.
 *
 * Decisions this encodes (confirmed by the driver through the assistant, not
 * inferred from the repository):
 *  - the empty return leg is NOT part of the live verdict; it belongs to the
 *    shift summary, so the live calculation uses an explicit zero;
 *  - net per hour is the ruler, and the kilometer budget is a veto that fires
 *    only when the trip would take more than twice its share of the remaining
 *    time;
 *  - the commission follows the on-screen badge, and falls back to an assumed
 *    8% that is marked as assumed wherever the card does not print it.
 */
object LiveOfferVerdictEngine {

    private val uberSystems = setOf(RideProviderSystem.UBER)
    private val didiFamilySystems = setOf(
        RideProviderSystem.DIDI,
        RideProviderSystem.WASALNY,
        RideProviderSystem.FLEX,
        RideProviderSystem.UNKNOWN,
    )

    fun evaluate(offer: RideOfferEvent, context: LiveVerdictContext): LiveOfferVerdict {
        val fare = offer.fareAmount
        if (fare == null) {
            return missing(
                fields = listOf("fareEgp"),
                reason = "السعر مش ظاهر على الشاشة — استنى لحظة لحد ما يظهر، أو افتح تفاصيل العرض في التطبيق.",
                headlineOverride = "مفيش حكم",
            )
        }

        val missingLegs = buildList {
            if (offer.pickupDistanceKm == null) add("pickupDistanceKm")
            if (offer.tripDistanceKm == null) add("tripDistanceKm")
            if (offer.pickupEtaMinutes == null) add("pickupEtaMinutes")
            if (offer.tripDurationMinutes == null) add("tripDurationMinutes")
        }
        if (missingLegs.isNotEmpty()) {
            return missing(missingLegs, "الشاشة مش بتعرض المسافات والدقايق كاملة")
        }

        if (context.blendedFuelCostEgpPerKm == null) return missing(listOf("fuelCostEgpPerKm"), "تكلفة الوقود لكل كم مش متظبطة")
        if (context.maintenanceCostEgpPerKm == null) return missing(listOf("maintenanceCostEgpPerKm"), "تكلفة الصيانة لكل كم مش متظبطة")
        if (context.targetNetPerHourEgp == null) return missing(listOf("targetNetPerHourEgp"), "هدف صافي الساعة مش متظبط")

        val (basis, commission, commissionSource) = fareBasis(offer, context)
        val minutes = requireNotNull(offer.pickupEtaMinutes) + requireNotNull(offer.tripDurationMinutes)

        val assessment = UnifiedRideEconomicsEngine.evaluate(
            UnifiedRideEconomicsInput(
                fareEgp = fare,
                fareBasis = basis,
                platformFeePercent = commission,
                pickupDistanceKm = requireNotNull(offer.pickupDistanceKm),
                tripDistanceKm = requireNotNull(offer.tripDistanceKm),
                // Confirmed rule: the empty return leg is priced in the shift summary, not here.
                emptyReturnDistanceKm = 0.0,
                durationMinutes = minutes,
                fuelConsumptionLitersPer100Km = null,
                fuelPriceEgpPerLiter = null,
                maintenanceCostEgpPerKm = context.maintenanceCostEgpPerKm,
                otherCostsEgp = context.otherCostEgp ?: 0.0,
                blendedFuelCostEgpPerKm = context.blendedFuelCostEgpPerKm,
                allocatedRentalCostEgp = 0.0,
            ),
        )
        if (assessment.status != UnifiedEconomicsStatus.READY) {
            return missing(
                assessment.missingInputs + assessment.validationErrors,
                "الحساب محتاج بيانات ناقصة",
            )
        }

        val baseNet = requireNotNull(assessment.netEgp)
        val totalKm = requireNotNull(assessment.totalDistanceKm)
        val target = context.targetNetPerHourEgp

        val hours = minutes / 60.0
        val applied = PlatformBonusPolicy.applicable(
            bonuses = context.bonuses,
            system = offer.system,
            serviceClass = context.serviceClass,
            minuteOfDay = context.minuteOfDay,
            tripsDoneInShift = context.tripsDoneInShift,
        )
        val bonusEgp = applied.perHourEgp * hours + applied.perTripEgp
        val net = baseNet + bonusEgp
        val netPerHour = net / hours
        val netPerKm = net / totalKm

        val distanceShare = sharePercent(totalKm, context.remainingShiftKilometers)
        val timeShare = sharePercent(minutes, context.remainingShiftMinutes)
        val kilometerVeto = distanceShare != null && timeShare != null &&
            timeShare > 0.0 && distanceShare > timeShare * KILOMETER_VETO_MULTIPLIER

        val baseAction = when {
            net <= 0.0 -> LiveVerdictAction.SKIP
            netPerHour >= target -> LiveVerdictAction.ACCEPT
            else -> LiveVerdictAction.WAIT
        }
        val action = if (kilometerVeto && baseAction == LiveVerdictAction.ACCEPT) {
            LiveVerdictAction.WAIT
        } else {
            baseAction
        }

        val suggestedBid = suggestBid(offer, context, commission, minutes)

        return LiveOfferVerdict(
            action = action,
            headlineArabic = headline(action),
            reasonArabic = buildString {
                append(reason(action, netPerHour, target, kilometerVeto, distanceShare, timeShare, commissionSource))
                if (applied.labelsArabic.isNotEmpty()) {
                    append(" ").append(applied.labelsArabic.joinToString(" · ")).append(".")
                }
                // Zero is the captain's own assumption, not a measured figure. Say so
                // on the card instead of letting it pass as a real cost.
                if (context.maintenanceCostEgpPerKm == 0.0) {
                    append(" الصيانة ٠ — مش محسوبة، عدّلها لو عايز.")
                }
            },
            netEgp = round(net),
            netPerHourEgp = round(netPerHour),
            netPerKmEgp = round(netPerKm),
            totalDistanceKm = round(totalKm),
            totalMinutes = round(minutes),
            commissionPercentUsed = commission ?: 0.0,
            commissionSource = commissionSource,
            kilometerVeto = kilometerVeto,
            distanceSharePercent = distanceShare?.let(::round),
            timeSharePercent = timeShare?.let(::round),
            suggestedBidEgp = suggestedBid,
            missingInputs = emptyList(),
            appliedBonusEgp = round(bonusEgp),
            bonusLabelsArabic = applied.labelsArabic,
            surgeNoteArabic = surgeNote(offer, context.surge),
        )
    }

    private fun fareBasis(
        offer: RideOfferEvent,
        context: LiveVerdictContext,
    ): Triple<RideOfferFareBasis, Double?, CommissionSource> {
        if (offer.system in uberSystems) {
            // The Uber driver keeps the displayed fare; the card states it is net of service fees.
            return Triple(
                RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE,
                null,
                CommissionSource.NOT_APPLICABLE,
            )
        }
        offer.commissionPercentOnScreen?.let { onScreen ->
            return Triple(RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE, onScreen, CommissionSource.ON_SCREEN)
        }
        return if (offer.system in didiFamilySystems) {
            Triple(
                RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE,
                context.platformCommissionPercent,
                CommissionSource.PLATFORM_RATE,
            )
        } else {
            Triple(RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, null, CommissionSource.NOT_APPLICABLE)
        }
    }

    /**
     * The lowest bid the platform offers that would clear both metrics, so the
     * driver can raise the price instead of dropping a trip that only misses on
     * the kilometer measure.
     */
    private fun suggestBid(
        offer: RideOfferEvent,
        context: LiveVerdictContext,
        commission: Double?,
        minutes: Double,
    ): Double? {
        val bids = offer.bidOptionsEgp
        if (bids.isEmpty()) return null
        val targetPerKm = context.targetNetPerKmEgp ?: return null
        val targetPerHour = context.targetNetPerHourEgp ?: return null
        val fuel = context.blendedFuelCostEgpPerKm ?: return null
        val maintenance = context.maintenanceCostEgpPerKm ?: return null
        val other = context.otherCostEgp ?: 0.0

        for (bid in bids.sorted()) {
            val assessment = UnifiedRideEconomicsEngine.evaluate(
                UnifiedRideEconomicsInput(
                    fareEgp = bid,
                    fareBasis = if (commission == null) {
                        RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
                    } else {
                        RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
                    },
                    platformFeePercent = commission,
                    pickupDistanceKm = requireNotNull(offer.pickupDistanceKm),
                    tripDistanceKm = requireNotNull(offer.tripDistanceKm),
                    emptyReturnDistanceKm = 0.0,
                    durationMinutes = minutes,
                    fuelConsumptionLitersPer100Km = null,
                    fuelPriceEgpPerLiter = null,
                    maintenanceCostEgpPerKm = maintenance,
                    otherCostsEgp = other,
                    blendedFuelCostEgpPerKm = fuel,
                    allocatedRentalCostEgp = 0.0,
                ),
            )
            if (assessment.status != UnifiedEconomicsStatus.READY) continue
            val perKm = assessment.netPerKmEgp ?: continue
            val perHour = assessment.netPerHourEgp ?: continue
            if (perKm >= targetPerKm && perHour >= targetPerHour) return bid
        }
        return null
    }

    /**
     * Surge is context, never money: the fare on the card already includes the
     * multiplier, so applying it again would count it twice.
     */
    private fun surgeNote(
        offer: RideOfferEvent,
        surge: SurgeContext?,
    ): String? {
        if (surge == null || surge.system != offer.system) return null
        if (!surge.multiplierMin.isFinite() || surge.multiplierMin <= 1.0) return null
        val max = surge.multiplierMax?.takeIf { it.isFinite() && it > surge.multiplierMin }
        val label = surge.areaLabel?.takeIf { it.isNotBlank() }?.let { " في $it" }.orEmpty()
        return if (max != null) {
            "المنطقة$label بسيرج ${formatDecimal(surge.multiplierMin)}x إلى ${formatDecimal(max)}x (السعر المعروض شامل السيرج)"
        } else {
            "المنطقة$label بسيرج ${formatDecimal(surge.multiplierMin)}x (السعر المعروض شامل السيرج)"
        }
    }

    private fun sharePercent(part: Double?, remaining: Double?): Double? {
        if (part == null || remaining == null) return null
        if (!part.isFinite() || !remaining.isFinite() || remaining <= 0.0) return null
        return part / remaining * 100.0
    }

    private fun headline(action: LiveVerdictAction): String = when (action) {
        LiveVerdictAction.ACCEPT -> "خد"
        LiveVerdictAction.WAIT -> "استنى"
        LiveVerdictAction.SKIP -> "سيب"
        LiveVerdictAction.NEEDS_DATA -> "مش متأكد"
    }

    private fun reason(
        action: LiveVerdictAction,
        netPerHour: Double,
        target: Double,
        kilometerVeto: Boolean,
        distanceShare: Double?,
        timeShare: Double?,
        commissionSource: CommissionSource,
    ): String = buildString {
        when (action) {
            LiveVerdictAction.ACCEPT ->
                append("صافي ${format(netPerHour)} جنيه/ساعة فوق هدفك ${format(target)}.")
            LiveVerdictAction.WAIT -> if (kilometerVeto) {
                append("مربح بالساعة لكنه ياكل ${format(distanceShare ?: 0.0)}% من باقي الكيلومترات")
                append(" مقابل ${format(timeShare ?: 0.0)}% من الوقت الباقي.")
            } else {
                append("صافي ${format(netPerHour)} جنيه/ساعة تحت هدفك ${format(target)}.")
            }
            LiveVerdictAction.SKIP ->
                append("صافي العائد مش موجب بعد الوقود والصيانة.")
            LiveVerdictAction.NEEDS_DATA ->
                append("بيانات ناقصة.")
        }
        if (commissionSource == CommissionSource.PLATFORM_RATE) {
            append(" العمولة ٨٪ سعر منصة ديدي، والشاشة دي مش كاتباها.")
        }
    }

    private fun missing(
        fields: List<String>,
        reason: String,
        headlineOverride: String? = null,
    ) = LiveOfferVerdict(
        action = LiveVerdictAction.NEEDS_DATA,
        headlineArabic = headlineOverride ?: headline(LiveVerdictAction.NEEDS_DATA),
        reasonArabic = reason,
        missingInputs = fields.distinct(),
    )

    private fun round(value: Double): Double =
        String.format(Locale.US, "%.2f", value).toDouble()

    private fun format(value: Double): String = String.format(Locale.US, "%.0f", value)

    private fun formatDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private const val KILOMETER_VETO_MULTIPLIER = 2.0
}
