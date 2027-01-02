package com.mosaabai.fleetcommander.notifications

/**
 * The app that produced the screen or notification. This is the intake gate:
 * the accessibility service only reads packages listed here.
 *
 * Wasalny and Flex are ride systems inside the DiDi app, not separate apps, so
 * the DiDi package covers them and the card badge decides the system.
 */

enum class RideProvider(
    val packageName: String,
    val displayName: String,
) {
    UBER("com.ubercab.driver", "Uber Driver"),
    DIDI("com.didiglobal.driver", "DiDi Captain");

    companion object {
        fun fromPackageName(packageName: String): RideProvider? =
            entries.firstOrNull { it.packageName == packageName }
    }
}

/**
 * The operating system named on the offer card itself.
 *
 * Wasalny aggregates more than one system inside one app: a card carries a
 * badge such as "Wasalny", "Flex" or "DiDi". The provider that pays and the
 * commission that applies follow the badge, not the app package.
 */
enum class RideProviderSystem(
    val arabicName: String,
    val englishName: String,
) {
    UBER("أوبر", "Uber"),
    DIDI("ديدي", "DiDi"),
    WASALNY("واصلني", "Wasalny"),
    FLEX("فلكس", "Flex"),
    UNKNOWN("غير معروف", "Unknown");

    val isBiddingSystem: Boolean
        get() = this == FLEX

    companion object {
        fun fromProvider(provider: RideProvider): RideProviderSystem = when (provider) {
            RideProvider.UBER -> UBER
            // The DiDi app hosts Wasalny and Flex; without a badge the system stays open.
            RideProvider.DIDI -> UNKNOWN
        }
    }
}

enum class RideDistanceMeaning {
    UNKNOWN,
    TO_PICKUP,
    TRIP,
}

enum class RideOfferParseStatus {
    DETECTED_PARTIAL,
    DETECTED_WITH_DETAILS,
}

/**
 * Structured offer data only. The original notification or screen text is
 * deliberately not retained.
 *
 * The two legs are kept separate because the platforms price them differently
 * and one of them is unpaid. [distanceKm] and [distanceMeaning] are kept for the
 * consumers written before the legs were split: they carry the paid leg when the
 * parser could identify it, and the single observed distance otherwise.
 */
data class RideOfferEvent(
    val id: String,
    val provider: RideProvider,
    val sourcePackage: String,
    val receivedAtEpochMillis: Long,
    val fareAmount: Double?,
    val currency: String?,
    val distanceKm: Double?,
    val distanceMeaning: RideDistanceMeaning,
    val pickup: String?,
    val destination: String?,
    val parseStatus: RideOfferParseStatus,
    val system: RideProviderSystem = RideProviderSystem.UNKNOWN,
    val pickupEtaMinutes: Double? = null,
    val pickupDistanceKm: Double? = null,
    val tripDurationMinutes: Double? = null,
    val tripDistanceKm: Double? = null,
    val commissionPercentOnScreen: Double? = null,
    val fareIncludesServiceFees: Boolean = false,
    val bidOptionsEgp: List<Double> = emptyList(),
) {
    /** Both legs and both durations are present: the offer can be priced as it is shown. */
    val hasCompleteLegs: Boolean
        get() = pickupDistanceKm != null &&
            tripDistanceKm != null &&
            pickupEtaMinutes != null &&
            tripDurationMinutes != null
}
