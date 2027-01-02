package com.mosaabai.fleetcommander.notifications

import com.mosaabai.fleetcommander.driving.RideOfferFreshnessPolicy
import com.mosaabai.fleetcommander.driving.RideOfferFreshnessStatus
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.OfferVerdictCard
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import com.mosaabai.fleetcommander.shift.VerdictAccent
import java.util.Calendar
import java.util.Locale

/** Whether the notification carried the whole offer, or only part of it. */
enum class NotificationVerdictCompleteness {
    FULL,
    PARTIAL,
}

/** One value the notification actually printed, for the driver to check the verdict against. */
data class NotificationFact(
    val labelArabic: String,
    val value: String,
)

/**
 * A verdict built from a notification.
 *
 * [bestCase] is true when the numbers are the best the offer can do, not its
 * result: an unknown leg or an unknown duration can only make the trip worse,
 * never better. The card says so instead of printing a number the driver would
 * read as exact.
 */
data class NotificationOfferVerdict(
    val action: LiveVerdictAction,
    val completeness: NotificationVerdictCompleteness,
    val card: OfferVerdictCard,
    val extractedFacts: List<NotificationFact> = emptyList(),
    val missing: List<String> = emptyList(),
    val bestCaseNetEgp: Double? = null,
    val bestCaseNetPerHourEgp: Double? = null,
    val requiredPayoutEgp: Double? = null,
    val knownDistanceKm: Double? = null,
    val knownMinutes: Double? = null,
    val bestCase: Boolean = false,
)

sealed interface NotificationVerdictOutcome {
    /** A screen offer: the full-data path owns it. */
    object NotFromNotification : NotificationVerdictOutcome

    /** A notification that is no longer an offer, such as a replay from the inbox. */
    object Expired : NotificationVerdictOutcome

    data class Verdict(val verdict: NotificationOfferVerdict) : NotificationVerdictOutcome
}

/**
 * The fallback verdict for an offer that arrived as a notification while the
 * driver was in another app.
 *
 * A notification rarely prints the whole offer. This class reads what it did
 * print (fare, system, legs, minutes) and judges the offer with the same
 * economics the screen path uses, on the numbers that are actually there:
 *
 *  - with both legs and both durations it hands the offer to
 *    [LiveOfferVerdictEngine], and the card says the notification was complete;
 *  - with part of them it computes the best case the offer can reach. An
 *    unknown leg can only add cost and an unknown duration can only add time,
 *    so the best case is an upper bound: if it is not positive the trip is a
 *    skip, and if it is under the driver's hourly target the trip cannot reach
 *    it. Both verdicts hold whatever the missing numbers are;
 *  - anything else is "مش متأكد" with the missing items named, never a guessed
 *    accept. An accept needs the worst case, and an unknown leg has no bound.
 *
 * The commission is never assumed here: the best case uses the fare as printed,
 * which can only overstate the payout, and the card says the number is before
 * the platform's cut.
 */
object NotificationOfferFallback {

    const val FULL_TAG = "من الإشعار · بيانات العرض كاملة"
    const val PARTIAL_TAG = "من الإشعار · بيانات العرض ناقصة"

    private const val MAX_MINUTES = 10_080.0

    fun evaluate(
        offer: RideOfferEvent,
        context: LiveVerdictContext,
        nowEpochMillis: Long,
    ): NotificationVerdictOutcome {
        if (!NotificationOfferSource.isNotificationSourced(offer)) {
            return NotificationVerdictOutcome.NotFromNotification
        }
        val freshness = RideOfferFreshnessPolicy.evaluate(offer, nowEpochMillis)
        if (freshness.status != RideOfferFreshnessStatus.FRESH) return NotificationVerdictOutcome.Expired
        return NotificationVerdictOutcome.Verdict(judge(offer, context))
    }

    private fun judge(offer: RideOfferEvent, context: LiveVerdictContext): NotificationOfferVerdict {
        val fare = egpFare(offer)
        val facts = factsOf(offer, fare)
        if (fare != null && offer.hasCompleteLegs) return completeVerdict(offer, context, facts)
        return partialVerdict(offer, context, fare, facts)
    }

    /**
     * The notification printed the whole offer, so the screen path's verdict
     * applies unchanged; only its origin is stated.
     */
    private fun completeVerdict(
        offer: RideOfferEvent,
        context: LiveVerdictContext,
        facts: List<NotificationFact>,
    ): NotificationOfferVerdict {
        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        val formatted = OfferVerdictFormatter.format(verdict, offerId = offer.id)
        return NotificationOfferVerdict(
            action = verdict.action,
            completeness = NotificationVerdictCompleteness.FULL,
            card = formatted.copy(reasonArabic = FULL_TAG + ": " + formatted.reasonArabic),
            extractedFacts = facts,
            missing = verdict.missingInputs,
            bestCaseNetEgp = verdict.netEgp,
            bestCaseNetPerHourEgp = verdict.netPerHourEgp,
            knownDistanceKm = verdict.totalDistanceKm,
            knownMinutes = verdict.totalMinutes,
            bestCase = false,
        )
    }

    private fun partialVerdict(
        offer: RideOfferEvent,
        context: LiveVerdictContext,
        fare: Double?,
        facts: List<NotificationFact>,
    ): NotificationOfferVerdict {
        if (fare == null) {
            return notSure(
                offer = offer,
                facts = facts,
                missing = listOf("fareEgp"),
                reason = "الإشعار مش فيه سعر مقروء بالجنيه، ومش هخمّن سعر.",
            )
        }

        val fuel = context.blendedFuelCostEgpPerKm?.takeIf { it.isFinite() && it >= 0.0 }
        val maintenance = context.maintenanceCostEgpPerKm?.takeIf { it.isFinite() && it >= 0.0 }
        val missingCosts = buildList {
            if (fuel == null) add("fuelCostEgpPerKm")
            if (maintenance == null) add("maintenanceCostEgpPerKm")
        }
        if (missingCosts.isNotEmpty()) {
            return notSure(
                offer = offer,
                facts = facts,
                missing = missingCosts,
                reason = "تكلفة الوقود أو الصيانة لكل كم مش متظبطة في ملف السيارة، فمش هحسب على رقم من عندي.",
                fare = fare,
            )
        }

        val other = context.otherCostEgp?.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val perKilometerCost = requireNotNull(fuel) + requireNotNull(maintenance)
        val knownDistanceKm = (offer.pickupDistanceKm ?: 0.0) + (offer.tripDistanceKm ?: 0.0)
        val knownMinutes = (offer.pickupEtaMinutes ?: 0.0) + (offer.tripDurationMinutes ?: 0.0)
        // The fare as printed is the most the driver can keep: any platform fee,
        // and every unknown kilometre, only take money away from it.
        val bestCaseNet = fare - knownDistanceKm * perKilometerCost - other
        val bestCasePerHour = if (knownMinutes > 0.0 && knownMinutes <= MAX_MINUTES) {
            bestCaseNet / (knownMinutes / 60.0)
        } else {
            null
        }
        val missingLegs = missingLegs(offer)

        if (bestCaseNet <= 0.0) {
            return verdict(
                offer = offer,
                action = LiveVerdictAction.SKIP,
                completeness = NotificationVerdictCompleteness.PARTIAL,
                facts = facts,
                missing = missingLegs,
                numbers = numbersLine(fare, knownMinutes, knownDistanceKm, bestCasePerHour, null),
                reason = PARTIAL_TAG +
                    ": بأحسن حالة، السعر مش مغطي التكلفة المعروفة. " +
                    "الحساب قبل خصم عمولة المنصة، والصافي الحقيقي أقل.",
                netEgp = bestCaseNet,
                perHour = bestCasePerHour,
                knownDistanceKm = knownDistanceKm,
                knownMinutes = knownMinutes,
            )
        }

        val target = context.targetNetPerHourEgp?.takeIf { it.isFinite() && it > 0.0 }
        if (target == null) {
            return notSure(
                offer = offer,
                facts = facts,
                missing = listOf("targetNetPerHourEgp"),
                reason = "هدف صافي الساعة مش متظبط، فمش هقدر أقول تستنى ولا لأ.",
                fare = fare,
                netEgp = bestCaseNet,
                perHour = bestCasePerHour,
                knownDistanceKm = knownDistanceKm,
                knownMinutes = knownMinutes,
            )
        }

        if (bestCasePerHour != null && bestCasePerHour < target) {
            return verdict(
                offer = offer,
                action = LiveVerdictAction.WAIT,
                completeness = NotificationVerdictCompleteness.PARTIAL,
                facts = facts,
                missing = missingLegs,
                numbers = numbersLine(fare, knownMinutes, knownDistanceKm, bestCasePerHour, null),
                reason = PARTIAL_TAG +
                    ": بأحسن حالة أقصى صافي " + money(bestCasePerHour) + " ج/ساعة، " +
                    "وده أقل من هدفك " + money(target) + ". " +
                    "الحساب قبل خصم عمولة المنصة، والنتيجة تبقى أقل.",
                netEgp = bestCaseNet,
                perHour = bestCasePerHour,
                knownDistanceKm = knownDistanceKm,
                knownMinutes = knownMinutes,
            )
        }

        // The best case clears the target, so the offer is only blocked by what the
        // notification left out: an unknown leg has no upper bound to accept on.
        val required = if (knownMinutes > 0.0 && knownMinutes <= MAX_MINUTES) {
            target * (knownMinutes / 60.0) + knownDistanceKm * perKilometerCost + other
        } else {
            null
        }
        return notSure(
            offer = offer,
            facts = facts,
            missing = missingLegs,
            reason = "العرض ممكن يعدّي هدفك، بس الإشعار مش فيه " +
                missingLegs.joinToString(" و ") { arabicName(it) } +
                "، فمش هأكد قبول من غيرها.",
            fare = fare,
            netEgp = bestCaseNet,
            perHour = bestCasePerHour,
            required = required,
            knownDistanceKm = knownDistanceKm,
            knownMinutes = knownMinutes,
        )
    }

    private fun verdict(
        offer: RideOfferEvent,
        action: LiveVerdictAction,
        completeness: NotificationVerdictCompleteness,
        facts: List<NotificationFact>,
        missing: List<String>,
        numbers: String,
        reason: String,
        netEgp: Double? = null,
        perHour: Double? = null,
        required: Double? = null,
        knownDistanceKm: Double? = null,
        knownMinutes: Double? = null,
    ): NotificationOfferVerdict = NotificationOfferVerdict(
        action = action,
        completeness = completeness,
        card = card(offer.id, action, numbers, reason),
        extractedFacts = facts,
        missing = missing,
        bestCaseNetEgp = netEgp?.let(::round),
        bestCaseNetPerHourEgp = perHour?.let(::round),
        requiredPayoutEgp = required?.let(::round),
        knownDistanceKm = knownDistanceKm?.let(::round),
        knownMinutes = knownMinutes?.let(::round),
        bestCase = true,
    )

    private fun notSure(
        offer: RideOfferEvent,
        facts: List<NotificationFact>,
        missing: List<String>,
        reason: String,
        fare: Double? = null,
        netEgp: Double? = null,
        perHour: Double? = null,
        required: Double? = null,
        knownDistanceKm: Double? = null,
        knownMinutes: Double? = null,
    ): NotificationOfferVerdict = verdict(
        offer = offer,
        action = LiveVerdictAction.NEEDS_DATA,
        completeness = NotificationVerdictCompleteness.PARTIAL,
        facts = facts,
        missing = missing,
        numbers = numbersLine(fare, knownMinutes, knownDistanceKm, perHour, required),
        reason = PARTIAL_TAG + ": " + reason,
        netEgp = netEgp,
        perHour = perHour,
        required = required,
        knownDistanceKm = knownDistanceKm,
        knownMinutes = knownMinutes,
    )

    private fun card(
        offerId: String,
        action: LiveVerdictAction,
        numbers: String,
        reason: String,
    ): OfferVerdictCard = OfferVerdictCard(
        headlineArabic = headlineOf(action),
        numbersArabic = numbers,
        reasonArabic = reason,
        accent = accentOf(action),
        ttlSeconds = OfferVerdictFormatter.DEFAULT_TTL_SECONDS,
        offerId = offerId,
    )

    /** The same four words [OfferVerdictFormatter] prints for the same action. */
    private fun headlineOf(action: LiveVerdictAction): String = when (action) {
        LiveVerdictAction.ACCEPT -> "خد"
        LiveVerdictAction.WAIT -> "استنى"
        LiveVerdictAction.SKIP -> "سيب"
        LiveVerdictAction.NEEDS_DATA -> "مش متأكد"
    }

    private fun accentOf(action: LiveVerdictAction): VerdictAccent = when (action) {
        LiveVerdictAction.ACCEPT -> VerdictAccent.GREEN
        LiveVerdictAction.WAIT -> VerdictAccent.AMBER
        LiveVerdictAction.SKIP -> VerdictAccent.RED
        LiveVerdictAction.NEEDS_DATA -> VerdictAccent.GREY
    }

    private fun numbersLine(
        fare: Double?,
        minutes: Double?,
        distanceKm: Double?,
        perHour: Double?,
        required: Double?,
    ): String = buildList {
        if (fare != null) add(money(fare) + " ج.م") else add("السعر مش ظاهر")
        if (minutes != null && minutes > 0.0) add(money(minutes) + " د")
        if (distanceKm != null && distanceKm > 0.0) add(decimal(distanceKm) + " كم")
        if (perHour != null) add("أقصى " + money(perHour) + " ج/ساعة")
        if (required != null) add("محتاج " + money(required) + " ج")
    }.joinToString(" · ")

    private fun factsOf(offer: RideOfferEvent, fare: Double?): List<NotificationFact> = buildList {
        add(NotificationFact("السعر", fare?.let { money(it) + " ج.م" } ?: "مش ظاهر"))
        add(NotificationFact("النظام", offer.system.arabicName))
        add(NotificationFact("وصل", clockOf(offer.receivedAtEpochMillis)))
        offer.pickupEtaMinutes?.let { add(NotificationFact("دقايق الاستلام", money(it))) }
        offer.pickupDistanceKm?.let { add(NotificationFact("مسافة الاستلام", decimal(it) + " كم")) }
        offer.tripDurationMinutes?.let { add(NotificationFact("مدة الرحلة", money(it))) }
        offer.tripDistanceKm?.let { add(NotificationFact("مسافة الرحلة", decimal(it) + " كم")) }
    }

    private fun missingLegs(offer: RideOfferEvent): List<String> = buildList {
        if (offer.pickupDistanceKm == null) add("pickupDistanceKm")
        if (offer.tripDistanceKm == null) add("tripDistanceKm")
        if (offer.pickupEtaMinutes == null) add("pickupEtaMinutes")
        if (offer.tripDurationMinutes == null) add("tripDurationMinutes")
    }

    private fun arabicName(field: String): String = when (field) {
        "fareEgp" -> "السعر"
        "pickupDistanceKm" -> "مسافة الاستلام"
        "tripDistanceKm" -> "مسافة الرحلة"
        "pickupEtaMinutes" -> "دقايق الاستلام"
        "tripDurationMinutes" -> "مدة الرحلة"
        "fuelCostEgpPerKm" -> "تكلفة الوقود لكل كم"
        "maintenanceCostEgpPerKm" -> "تكلفة الصيانة لكل كم"
        "targetNetPerHourEgp" -> "هدف صافي الساعة"
        else -> field
    }

    /** Only a fare the notification printed in EGP is used; another currency is not converted. */
    private fun egpFare(offer: RideOfferEvent): Double? {
        val amount = offer.fareAmount ?: return null
        if (!amount.isFinite() || amount <= 0.0) return null
        val currency = offer.currency ?: return null
        if (!currency.equals("EGP", ignoreCase = true)) return null
        return amount
    }

    private fun clockOf(epochMillis: Long): String {
        if (epochMillis <= 0L) return "غير معروف"
        val calendar = Calendar.getInstance().apply { timeInMillis = epochMillis }
        return String.format(
            Locale.US,
            "%02d:%02d",
            calendar.get(Calendar.HOUR_OF_DAY),
            calendar.get(Calendar.MINUTE),
        )
    }

    private fun round(value: Double): Double =
        String.format(Locale.US, "%.2f", value).toDouble()

    private fun money(value: Double): String =
        if (value >= 100.0) String.format(Locale.US, "%.0f", value) else decimal(value)

    private fun decimal(value: Double): String =
        if (value == value.toLong().toDouble()) {
            String.format(Locale.US, "%.0f", value)
        } else {
            String.format(Locale.US, "%.1f", value)
        }
}
