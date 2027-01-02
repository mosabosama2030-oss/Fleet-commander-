package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.notifications.RideProviderSystem

enum class BonusKind {
    /** Paid per hour worked inside a time window, e.g. Uber `+Boost 52 EGP/hour`. */
    PER_HOUR,

    /** Paid per completed trip, e.g. DiDi `8-16 EGP` that varies with the hour. */
    PER_TRIP,

    /** Paid once when a trip counter reaches its target, e.g. Wasalny `67 EGP on 9 trips`. */
    TRIP_COUNT_TARGET,
}

/**
 * One bonus the driver can see on the platform's own screen.
 *
 * Every field comes from the screen: the amount, the window, the service class
 * and the counter. A bonus the app has not seen is absent, not assumed.
 */
data class PlatformBonus(
    val system: RideProviderSystem,
    val kind: BonusKind,
    val amountEgp: Double,
    val amountMaxEgp: Double? = null,
    val startMinuteOfDay: Int? = null,
    val endMinuteOfDay: Int? = null,
    val serviceClass: String? = null,
    val tripsRequired: Int? = null,
    val tripsDone: Int? = null,
)

/**
 * The multiplier the map screen shows for the driver's current area.
 *
 * The fare on the offer card already includes the multiplier, so it is never
 * applied to the fare again. It travels with the verdict as context only.
 */
data class SurgeContext(
    val system: RideProviderSystem,
    val multiplierMin: Double,
    val multiplierMax: Double? = null,
    val observedAtEpochMillis: Long,
    val areaLabel: String? = null,
)

data class AppliedBonus(
    val perHourEgp: Double = 0.0,
    val perTripEgp: Double = 0.0,
    val labelsArabic: List<String> = emptyList(),
)

/**
 * Selects the bonuses that pay for this offer.
 *
 * Windows are inclusive of their start minute and exclusive of their end, which
 * is how the platform cards read (`8 AM - 11 AM`). A bonus with no window is
 * always on. A service class on the bonus must match the offer's class.
 */
object PlatformBonusPolicy {

    fun applicable(
        bonuses: List<PlatformBonus>,
        system: RideProviderSystem,
        serviceClass: String?,
        minuteOfDay: Int?,
        tripsDoneInShift: Int?,
    ): AppliedBonus {
        if (bonuses.isEmpty()) return AppliedBonus()
        var perHour = 0.0
        var perTrip = 0.0
        val labels = mutableListOf<String>()

        for (bonus in bonuses) {
            if (bonus.system != system) continue
            if (!bonus.serviceClass.isNullOrBlank() &&
                bonus.serviceClass.trim().lowercase() != serviceClass?.trim()?.lowercase()
            ) {
                continue
            }
            if (!insideWindow(bonus, minuteOfDay)) continue

            when (bonus.kind) {
                BonusKind.PER_HOUR -> {
                    if (bonus.amountEgp <= 0.0) continue
                    perHour += bonus.amountEgp
                    labels += "بونص ${format(bonus.amountEgp)} ج/ساعة"
                }
                BonusKind.PER_TRIP -> {
                    if (bonus.amountEgp <= 0.0) continue
                    perTrip += bonus.amountEgp
                    labels += if (bonus.amountMaxEgp != null) {
                        "بونص مشوار ${format(bonus.amountEgp)}-${format(bonus.amountMaxEgp)} ج"
                    } else {
                        "بونص مشوار ${format(bonus.amountEgp)} ج"
                    }
                }
                BonusKind.TRIP_COUNT_TARGET -> {
                    val required = bonus.tripsRequired ?: continue
                    val done = tripsDoneInShift ?: bonus.tripsDone ?: continue
                    val remaining = required - done
                    if (remaining <= 0 || bonus.amountEgp <= 0.0) continue
                    // The trip that closes the counter carries the whole remaining bonus;
                    // before that, the bonus is spread over the trips it still needs.
                    val marginal = if (remaining == 1) bonus.amountEgp else bonus.amountEgp / remaining
                    perTrip += marginal
                    labels += if (remaining == 1) {
                        "المشوار ده بيقفل بونص ${format(bonus.amountEgp)} ج"
                    } else {
                        "بونص ${format(bonus.amountEgp)} ج على $required مشاوير (فاضل $remaining)"
                    }
                }
            }
        }
        return AppliedBonus(perHour, perTrip, labels)
    }

    private fun insideWindow(bonus: PlatformBonus, minuteOfDay: Int?): Boolean {
        val start = bonus.startMinuteOfDay
        val end = bonus.endMinuteOfDay
        if (start == null || end == null) return true
        val minute = minuteOfDay ?: return false
        if (minute !in 0..1_439) return false
        return if (start <= end) {
            minute in start until end
        } else {
            // A window that crosses midnight, e.g. 20:00 - 02:00.
            minute >= start || minute < end
        }
    }

    private fun format(value: Double): String =
        java.lang.String.format(java.util.Locale.US, "%.0f", value)
}
