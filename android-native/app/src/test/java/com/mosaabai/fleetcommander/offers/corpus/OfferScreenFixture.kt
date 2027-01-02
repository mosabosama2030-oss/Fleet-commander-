package com.mosaabai.fleetcommander.offers.corpus

import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import com.mosaabai.fleetcommander.shift.CommissionSource
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import java.io.File

/** Where a fixture's screen text came from. */
enum class FixtureOrigin {
    /** Verbatim text of a screen the driver sent from his own handset. */
    REAL_SCREEN,

    /** Built on the same layout to cover a case the real screens did not hit. */
    CONSTRUCTED_EDGE,
}

/**
 * One offer screen, the fields the reader must extract from it, and the verdict
 * the driver must see on the overlay.
 *
 * The text itself lives in `src/test/resources/offer-screens/<fileName>`, not in
 * Kotlin: a fixture is evidence, so a diff of the text is a diff of the evidence,
 * and any harness (this suite, the parser corpus, a future parity runner) reads
 * the same bytes.
 */
data class OfferScreenFixture(
    val id: String,
    val fileName: String,
    val origin: FixtureOrigin,
    val provider: RideProvider,
    val note: String,
    /** Empty means the screen must produce no offer at all. */
    val offers: List<ExpectedOffer> = emptyList(),
    /** One verdict per offer, scored against [OfferFixtureContext.standard]. */
    val verdicts: List<ExpectedVerdict> = emptyList(),
) {
    val text: String by lazy { OfferScreenFixtureLoader.read(fileName) }
}

/** What the parser must read off one card. */
data class ExpectedOffer(
    val system: RideProviderSystem,
    val fareEgp: Double,
    val commissionPercentOnScreen: Double?,
    val pickupEtaMinutes: Double,
    val pickupDistanceKm: Double,
    val tripDurationMinutes: Double,
    val tripDistanceKm: Double,
    /** Bid chips printed on the card; `null` means this fixture does not assert them. */
    val bidOptionsEgp: List<Double>? = null,
)

/** What the driver must be told about that card. */
data class ExpectedVerdict(
    val action: LiveVerdictAction,
    val netEgp: Double,
    val netPerHourEgp: Double,
    val netPerKmEgp: Double,
    val totalDistanceKm: Double,
    val totalMinutes: Double,
    val commissionSource: CommissionSource,
    val kilometerVeto: Boolean = false,
    val suggestedBidEgp: Double? = null,
    /**
     * False only where the card's non-offer amounts are currently picked up as
     * bid chips (see the fixture note); the suite then asserts everything else
     * instead of locking a wrong suggestion in as expected behaviour.
     */
    val assertsSuggestedBid: Boolean = true,
)

internal object OfferScreenFixtureLoader {
    private const val ROOT = "offer-screens"

    /**
     * Reads a fixture from the test classpath, and falls back to the source tree
     * when a harness runs the tests without the resources directory on it (the
     * plain kotlinc + JUnit check does). Set `-Doffer.fixtures.dir=<dir>` to point
     * at the directory directly.
     */
    fun read(fileName: String): String {
        val resourcePath = "$ROOT/$fileName"
        OfferScreenFixtureLoader::class.java.classLoader?.getResourceAsStream(resourcePath)
            ?.let { stream ->
                return stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            }

        val tried = mutableListOf<String>()
        for (candidate in candidates(fileName)) {
            tried += candidate.path
            if (candidate.isFile) return candidate.readText(Charsets.UTF_8)
        }
        error(
            "fixture $fileName is neither on the test classpath ($resourcePath) nor on disk; " +
                "tried: ${tried.joinToString()}",
        )
    }

    private fun candidates(fileName: String): List<File> = buildList {
        System.getProperty("offer.fixtures.dir")?.let { add(File(it, fileName)) }
        val roots = listOf(
            "src/test/resources",
            "app/src/test/resources",
            "android-native/app/src/test/resources",
        )
        val bases = listOf(File("."), File(System.getProperty("user.dir") ?: "."))
        for (base in bases) {
            for (root in roots) {
                add(File(File(base, root), "$ROOT/$fileName"))
            }
        }
    }
}

/**
 * The one context every fixture is scored against.
 *
 *  - fuel 1.5 EGP/km is the rate the driver confirmed for his own car;
 *  - maintenance is held at 0 so the expected figures are the same hand
 *    arithmetic he does on the card (fuel only), not a number he never saw;
 *  - 187.5 EGP/hour = (1000 net shift goal + 500 shift rent) / 8 hours;
 *  - the 5.0 EGP/km floor and the 480 min / 200 km shift budget are the ones
 *    LiveOfferVerdictEngineTest uses, so the two suites cannot drift apart.
 */
object OfferFixtureContext {
    const val FUEL_EGP_PER_KM = 1.5
    const val NET_PER_HOUR_TARGET_EGP = 187.5
    const val NET_PER_KM_FLOOR_EGP = 5.0
    const val SHIFT_MINUTES = 480.0
    const val SHIFT_KILOMETERS = 200.0

    val standard: LiveVerdictContext = LiveVerdictContext(
        blendedFuelCostEgpPerKm = FUEL_EGP_PER_KM,
        maintenanceCostEgpPerKm = 0.0,
        otherCostEgp = 0.0,
        targetNetPerHourEgp = NET_PER_HOUR_TARGET_EGP,
        targetNetPerKmEgp = NET_PER_KM_FLOOR_EGP,
        remainingShiftMinutes = SHIFT_MINUTES,
        remainingShiftKilometers = SHIFT_KILOMETERS,
    )
}
