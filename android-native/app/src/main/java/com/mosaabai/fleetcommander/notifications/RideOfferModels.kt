package com.mosaabai.fleetcommander.notifications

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

enum class RideDistanceMeaning {
    UNKNOWN,
    TO_PICKUP,
    TRIP,
}

enum class RideOfferParseStatus {
    DETECTED_PARTIAL,
    DETECTED_WITH_DETAILS,
}

/** Structured notification data only. The original notification text is deliberately not retained. */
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
)
