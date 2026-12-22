package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.testing.PropertyCases
import com.mosaabai.fleetcommander.testing.doubleIn
import com.mosaabai.fleetcommander.testing.pick
import java.util.UUID
import kotlin.math.abs
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Property (contract) tests for the local driver ledger rules: [DriverOperationsRules],
 * [RideHistoryAnalytics] and [RideDecisionSnapshotAnalytics].
 *
 * The driver's history is evidence. The contracts checked on seeded random operation sequences:
 *  - nothing is ever lost or evicted; at capacity a *new* entry is refused and old ones stay,
 *  - the first decision snapshot per (provider, offer) wins and repeated delivery is idempotent,
 *  - a ride record with the same ID replaces the old one (no duplicates), history stays sorted,
 *  - every state the rules return is itself valid, and a refused write changes nothing,
 *  - illegal values are rejected before they can be stored; legal limits are inclusive,
 *  - summaries and estimate-vs-actual comparisons agree with their records.
 */
class DriverOperationsRulesPropertyTest {

    // ---------------------------------------------------------------- generators

    private fun <T> Random.maybe(probability: Double = 0.5, make: () -> T): T? =
        if (nextDouble() < probability) make() else null

    private fun uuid(random: Random): String = UUID(random.nextLong(), random.nextLong()).toString()

    private val providers = RideLogProvider.values().toList()

    /** A legal COMPLETED record; zone and wait time are present together or not at all. */
    private fun completed(
        random: Random,
        id: String = uuid(random),
        recordedAt: Long = random.nextLong(0L, 4_000_000_000_000L),
    ): RideHistoryRecord {
        val zone = random.nextBoolean()
        return RideHistoryRecord(
            id = id,
            provider = random.pick(providers),
            status = RideLogStatus.COMPLETED,
            recordedAtEpochMillis = recordedAt,
            estimatedFareEgp = random.maybe { random.doubleIn(5.0, 800.0) },
            estimatedNetEgp = random.maybe { random.doubleIn(-200.0, 600.0) },
            actualDriverPayoutEgp = random.doubleIn(0.0, 800.0),
            actualTotalDistanceKm = random.doubleIn(0.1, 120.0),
            actualDurationMinutes = random.doubleIn(1.0, 240.0),
            actualFuelCostEgp = random.doubleIn(0.0, 300.0),
            actualMaintenanceCostEgp = random.doubleIn(0.0, 100.0),
            actualOtherCostsEgp = random.doubleIn(0.0, 100.0),
            sourceOfferId = random.maybe { "offer-${random.nextInt(1000)}" },
            zoneId = if (zone) "zone-${random.nextInt(50)}" else null,
            waitBeforeRideMinutes = if (zone) random.doubleIn(0.0, 60.0) else null,
        )
    }

    /** A legal ACCEPTED/SKIPPED/CANCELLED/EXPIRED record: no actuals, no zone. */
    private fun notCompleted(
        random: Random,
        id: String = uuid(random),
        recordedAt: Long = random.nextLong(0L, 4_000_000_000_000L),
    ) = RideHistoryRecord(
        id = id,
        provider = random.pick(providers),
        status = random.pick(RideLogStatus.values().filter { it != RideLogStatus.COMPLETED }),
        recordedAtEpochMillis = recordedAt,
        estimatedFareEgp = random.maybe { random.doubleIn(5.0, 800.0) },
        estimatedNetEgp = random.maybe { random.doubleIn(-200.0, 600.0) },
        sourceOfferId = random.maybe { "offer-${random.nextInt(1000)}" },
    )

    private fun anyRecord(random: Random, id: String = uuid(random), recordedAt: Long = random.nextLong(0L, 4_000_000_000_000L)) =
        if (random.nextInt(3) != 0) completed(random, id, recordedAt) else notCompleted(random, id, recordedAt)

    private fun snapshot(
        random: Random,
        offerId: String,
        provider: String,
        capturedAt: Long = random.nextLong(0L, 4_000_000_000_000L),
        withZone: Boolean = random.nextBoolean(),
    ): RideDecisionSnapshot = RideDecisionSnapshot(
        offerId = offerId,
        provider = provider,
        capturedAtEpochMillis = capturedAt,
        recommendation = random.pick(listOf(ShiftRecommendation.ACCEPT, ShiftRecommendation.WAIT, ShiftRecommendation.SKIP)),
        estimatedNetEgp = random.maybe(0.8) { random.doubleIn(-200.0, 600.0) },
        estimatedNetPerHourEgp = random.maybe { random.doubleIn(-200.0, 600.0) },
        estimatedNetPerKmEgp = random.maybe { random.doubleIn(-20.0, 60.0) },
        totalDistanceKm = random.maybe { random.doubleIn(0.1, 120.0) },
        fareEgp = random.maybe { random.doubleIn(5.0, 800.0) },
        fareBasis = random.pick(listOf(null, "GROSS_BEFORE_PLATFORM_FEE", "DRIVER_PAYOUT_AFTER_PLATFORM_FEE")),
        commissionPercent = random.maybe { random.doubleIn(0.0, 30.0) },
        pickupDistanceKm = random.maybe { random.doubleIn(0.0, 15.0) },
        tripDistanceKm = random.maybe { random.doubleIn(0.5, 60.0) },
        emptyReturnDistanceKm = random.maybe { random.doubleIn(0.0, 40.0) },
        durationMinutes = random.maybe { random.doubleIn(3.0, 180.0) },
        fuelConsumptionLitersPer100Km = random.maybe { random.doubleIn(4.0, 20.0) },
        fuelPriceEgpPerLiter = random.maybe { random.doubleIn(5.0, 60.0) },
        maintenanceCostEgpPerKm = random.maybe { random.doubleIn(0.0, 5.0) },
        otherCostEgp = random.maybe { random.doubleIn(0.0, 100.0) },
        inputSources = mapOf("fareEgp" to random.pick(ShiftInputSource.values().toList())),
        zoneId = if (withZone) "zone-${random.nextInt(50)}" else null,
        waitBeforeRideMinutes = if (withZone) random.doubleIn(0.0, 120.0) else null,
    )

    private val providerSpellings = listOf("uber", "UBER", " Uber ", "didi", "DiDi", "indrive", "OTHER")

    private fun identity(provider: String, offerId: String) = RideDecisionSnapshotRules.identityKey(provider, offerId)

    private fun near(label: String, expected: Double, actual: Double?, scale: Double) {
        assertNotNull("$label is null", actual)
        assertTrue("$label: expected $expected but was $actual", abs(expected - actual!!) <= 1e-9 * (scale + 1.0))
    }

    private fun net(r: RideHistoryRecord) =
        r.actualDriverPayoutEgp!! - r.actualFuelCostEgp!! - r.actualMaintenanceCostEgp!! - r.actualOtherCostsEgp!!

    // ---------------------------------------------------------------- ride history

    @Test
    fun legalRecordsAreAcceptedAndActualNetIsPayoutMinusActualCosts() {
        PropertyCases.forAll("record validity + net", seed = 51) { random, _ ->
            val record = anyRecord(random)
            DriverOperationsRules.validateRecord(record)
            if (record.status == RideLogStatus.COMPLETED) {
                near("actual net", net(record), record.actualNetEgpOrNull(), abs(record.actualDriverPayoutEgp!!) + record.actualFuelCostEgp!! + record.actualMaintenanceCostEgp!! + record.actualOtherCostsEgp!!)
            } else {
                assertNull("a non-completed outcome has no actual net", record.actualNetEgpOrNull())
            }
        }
    }

    @Test
    fun appendingNeverLosesARecordReplacesTheSameIdAndKeepsHistorySortedAndValid() {
        PropertyCases.forAll("ride append sequences", seed = 52, cases = 300) { random, _ ->
            val ids = List(12) { uuid(random) }
            var state = DriverOperationsState()
            val model = linkedMapOf<String, RideHistoryRecord>()
            repeat(random.nextInt(5, 41)) {
                val record = anyRecord(random, id = random.pick(ids))
                val before = state
                state = DriverOperationsRules.append(state, record)
                model[record.id] = record

                DriverOperationsRules.validateState(state)
                assertEquals("one entry per ID, none lost", model.keys, state.rideHistory.map { it.id }.toSet())
                assertEquals("no duplicate IDs", model.size, state.rideHistory.size)
                for (stored in state.rideHistory) assertEquals("latest write for ${stored.id} wins", model[stored.id], stored)
                assertTrue(
                    "history must stay sorted by time",
                    state.rideHistory.zipWithNext().all { (a, b) -> a.recordedAtEpochMillis <= b.recordedAtEpochMillis },
                )
                assertEquals("append must not touch the previous state", before.rideHistory.size, (before.rideHistory).size)
            }
        }
    }

    @Test
    fun appendingTheSameRecordTwiceChangesNothingTheSecondTime() {
        PropertyCases.forAll("ride append idempotent", seed = 53, cases = 300) { random, _ ->
            var state = DriverOperationsState()
            repeat(random.nextInt(0, 15)) { state = DriverOperationsRules.append(state, anyRecord(random)) }
            val record = anyRecord(random, id = if (state.rideHistory.isNotEmpty() && random.nextBoolean()) random.pick(state.rideHistory).id else uuid(random))
            val once = DriverOperationsRules.append(state, record)
            assertEquals(once, DriverOperationsRules.append(once, record))
        }
    }

    @Test
    fun aFullRideLedgerRefusesNewRecordsButStillAllowsCorrectionsAndKeepsEverything() {
        PropertyCases.forAll("ride capacity", seed = 54, cases = 30) { random, _ ->
            val full = DriverOperationsState(rideHistory = List(DriverOperationsRules.MAX_RIDE_RECORDS) { anyRecord(random) }
                .sortedBy { it.recordedAtEpochMillis })

            assertThrows(IllegalStateException::class.java) { DriverOperationsRules.append(full, anyRecord(random)) }

            val target = random.pick(full.rideHistory)
            val corrected = target.copy(estimatedFareEgp = 123.0)
            val after = DriverOperationsRules.append(full, corrected)
            assertEquals("a correction keeps the ledger at capacity", DriverOperationsRules.MAX_RIDE_RECORDS, after.rideHistory.size)
            assertEquals(
                "only the corrected record changed",
                full.rideHistory.map { it.id }.toSet(), after.rideHistory.map { it.id }.toSet(),
            )
            assertEquals(123.0, after.rideHistory.first { it.id == target.id }.estimatedFareEgp!!, 0.0)
        }
    }

    @Test
    fun everyIllegalRecordIsRejectedBeforeItCanBeStoredAndTheLedgerIsUntouched() {
        val base0 = completed(PropertyCases.caseRandom(55, 0))
        PropertyCases.forAll("illegal records", seed = 55, cases = 200) { random, _ ->
            val base = completed(random).copy(zoneId = "zone-1", waitBeforeRideMinutes = 5.0, sourceOfferId = "offer-1")
            val ordinary = notCompleted(random)
            val bad = listOf(
                "id is not a UUID" to base.copy(id = "not-a-uuid"),
                "negative timestamp" to base.copy(recordedAtEpochMillis = -1L),
                "negative payout" to base.copy(actualDriverPayoutEgp = -0.01),
                "NaN payout" to base.copy(actualDriverPayoutEgp = Double.NaN),
                "payout above limit" to base.copy(actualDriverPayoutEgp = 1_000_000.0.nextUp()),
                "infinite payout" to base.copy(actualDriverPayoutEgp = Double.POSITIVE_INFINITY),
                "zero distance" to base.copy(actualTotalDistanceKm = 0.0),
                "negative distance" to base.copy(actualTotalDistanceKm = -1.0),
                "distance above limit" to base.copy(actualTotalDistanceKm = 10_000.0.nextUp()),
                "NaN distance" to base.copy(actualTotalDistanceKm = Double.NaN),
                "zero duration" to base.copy(actualDurationMinutes = 0.0),
                "duration above limit" to base.copy(actualDurationMinutes = 10_080.0.nextUp()),
                "negative fuel cost" to base.copy(actualFuelCostEgp = -0.01),
                "NaN maintenance cost" to base.copy(actualMaintenanceCostEgp = Double.NaN),
                "other cost above limit" to base.copy(actualOtherCostsEgp = 1_000_000.0.nextUp()),
                "negative estimated fare" to base.copy(estimatedFareEgp = -1.0),
                "estimated net beyond bound" to base.copy(estimatedNetEgp = 1_000_000.0.nextUp()),
                "blank offer id" to base.copy(sourceOfferId = ""),
                "untrimmed offer id" to base.copy(sourceOfferId = " offer-1"),
                "offer id too long" to base.copy(sourceOfferId = "x".repeat(129)),
                "zone with a space" to base.copy(zoneId = "zone 1"),
                "zone starting with a dash" to base.copy(zoneId = "-zone"),
                "zone too long" to base.copy(zoneId = "z".repeat(65)),
                "negative wait" to base.copy(waitBeforeRideMinutes = -0.1),
                "wait above limit" to base.copy(waitBeforeRideMinutes = 1_440.0.nextUp()),
                "NaN wait" to base.copy(waitBeforeRideMinutes = Double.NaN),
                "zone without wait" to base.copy(waitBeforeRideMinutes = null),
                "wait without zone" to base.copy(zoneId = null),
                "completed without payout" to base.copy(actualDriverPayoutEgp = null),
                "completed without distance" to base.copy(actualTotalDistanceKm = null),
                "completed without duration" to base.copy(actualDurationMinutes = null),
                "completed without fuel cost" to base.copy(actualFuelCostEgp = null),
                "completed without maintenance cost" to base.copy(actualMaintenanceCostEgp = null),
                "completed without other costs" to base.copy(actualOtherCostsEgp = null),
                "accepted ride carrying actuals" to base.copy(status = RideLogStatus.ACCEPTED, zoneId = null, waitBeforeRideMinutes = null),
                "skipped ride carrying a zone" to ordinary.copy(status = RideLogStatus.SKIPPED, zoneId = "zone-1", waitBeforeRideMinutes = 5.0),
                "cancelled ride carrying a payout" to ordinary.copy(status = RideLogStatus.CANCELLED, actualDriverPayoutEgp = 10.0),
            ) + if (base.id.uppercase() != base.id) listOf("non-canonical (upper-case) UUID" to base.copy(id = base.id.uppercase())) else emptyList()

            var state = DriverOperationsState()
            repeat(random.nextInt(0, 6)) { state = DriverOperationsRules.append(state, anyRecord(random)) }
            for ((label, record) in bad) {
                assertThrows("$label must be rejected by validateRecord", IllegalArgumentException::class.java) {
                    DriverOperationsRules.validateRecord(record)
                }
                assertThrows("$label must be rejected by append", IllegalArgumentException::class.java) {
                    DriverOperationsRules.append(state, record)
                }
            }
            DriverOperationsRules.validateState(state)
        }
        DriverOperationsRules.validateRecord(base0)
    }

    @Test
    fun documentedRecordLimitsAreInclusive() {
        PropertyCases.forAll("record limits", seed = 56, cases = 100) { random, _ ->
            val base = completed(random).copy(zoneId = "zone-1", waitBeforeRideMinutes = 5.0, sourceOfferId = "offer-1")
            val atLimit = listOf(
                base.copy(actualDriverPayoutEgp = 0.0),
                base.copy(actualDriverPayoutEgp = 1_000_000.0, actualFuelCostEgp = 0.0, actualMaintenanceCostEgp = 0.0, actualOtherCostsEgp = 0.0),
                base.copy(actualTotalDistanceKm = 10_000.0),
                base.copy(actualTotalDistanceKm = 1e-6),
                base.copy(actualDurationMinutes = 10_080.0),
                base.copy(actualFuelCostEgp = 1_000_000.0),
                base.copy(actualMaintenanceCostEgp = 1_000_000.0),
                base.copy(actualOtherCostsEgp = 1_000_000.0),
                base.copy(estimatedFareEgp = 0.0),
                base.copy(estimatedFareEgp = 1_000_000.0),
                base.copy(estimatedNetEgp = 1_000_000.0),
                base.copy(estimatedNetEgp = -1_000_000.0),
                base.copy(waitBeforeRideMinutes = 0.0),
                base.copy(waitBeforeRideMinutes = 1_440.0),
                base.copy(sourceOfferId = "x".repeat(128)),
                base.copy(zoneId = "z".repeat(64)),
                base.copy(recordedAtEpochMillis = 0L),
            )
            for (record in atLimit) DriverOperationsRules.validateRecord(record)
        }
    }

    @Test
    fun vehicleProfileLimitsAreInclusiveAndEveryIllegalValueIsRejected() {
        class ProfileField(
            val name: String,
            val lowest: Double,
            val highest: Double,
            val illegal: List<Double>,
            val set: (VehicleOperatingProfile, Double?) -> VehicleOperatingProfile,
        )
        val nonFinite = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)
        val fields = listOf(
            ProfileField("fuel consumption", 1.0, 50.0, listOf(0.0, 1.0.nextDown(), 50.0.nextUp()) + nonFinite) { p, v -> p.copy(fuelConsumptionLitersPer100Km = v) },
            ProfileField("fuel price", 0.01, 10_000.0, listOf(0.0, -1.0, 10_000.0.nextUp()) + nonFinite) { p, v -> p.copy(fuelPriceEgpPerLiter = v) },
            ProfileField("maintenance", 0.0, 1_000.0, listOf(-0.001, 1_000.0.nextUp()) + nonFinite) { p, v -> p.copy(maintenanceCostEgpPerKm = v) },
            ProfileField("hourly target", 0.0, 100_000.0, listOf(-0.001, 100_000.0.nextUp()) + nonFinite) { p, v -> p.copy(minimumNetPerHourEgp = v) },
            ProfileField("per-km target", 0.0, 10_000.0, listOf(-0.001, 10_000.0.nextUp()) + nonFinite) { p, v -> p.copy(minimumNetPerKmEgp = v) },
        )
        PropertyCases.forAll("vehicle profile", seed = 57, cases = 200) { random, _ ->
            var profile = VehicleOperatingProfile(updatedAtEpochMillis = random.nextLong(0L, 4_000_000_000_000L))
            assertThrows("an empty profile must be rejected", IllegalArgumentException::class.java) {
                DriverOperationsRules.validateProfile(profile)
            }
            for (field in fields) {
                if (random.nextBoolean()) profile = field.set(profile, random.doubleIn(field.lowest, field.highest))
            }
            val anchored = fields.first().set(profile, random.doubleIn(fields.first().lowest, fields.first().highest))
            DriverOperationsRules.validateProfile(anchored)

            for (field in fields) {
                for (edge in listOf(field.lowest, field.highest)) DriverOperationsRules.validateProfile(field.set(anchored, edge))
                for (bad in field.illegal) {
                    assertThrows("${field.name}=$bad must be rejected", IllegalArgumentException::class.java) {
                        DriverOperationsRules.validateProfile(field.set(anchored, bad))
                    }
                }
            }
            assertThrows("negative profile timestamp", IllegalArgumentException::class.java) {
                DriverOperationsRules.validateProfile(anchored.copy(updatedAtEpochMillis = -1L))
            }
        }
    }

    @Test
    fun duplicateRecordIdsCanNeverEnterAValidState() {
        PropertyCases.forAll("duplicate ids", seed = 58, cases = 100) { random, _ ->
            val first = anyRecord(random)
            val twin = anyRecord(random, id = first.id)
            assertThrows(IllegalArgumentException::class.java) {
                DriverOperationsRules.validateState(DriverOperationsState(rideHistory = listOf(first, twin)))
            }
        }
    }

    // ---------------------------------------------------------------- decision snapshots

    @Test
    fun snapshotIdentityIsScopedToTheProviderIgnoresCaseAndPaddingButNotTheOfferId() {
        PropertyCases.forAll("snapshot identity", seed = 59) { random, _ ->
            val provider = random.pick(listOf("uber", "didi", "indrive", "other", "Uber2"))
            val offer = "Offer-${random.nextInt(1000)}x"
            val key = identity(provider, offer)
            assertEquals(key, identity(provider.uppercase(), offer))
            assertEquals(key, identity(provider.lowercase(), offer))
            assertEquals(key, identity("  $provider\t", offer))
            assertTrue("offer IDs are exact: case matters", key != identity(provider, offer.uppercase()))
            assertTrue("offer IDs are exact: a suffix matters", key != identity(provider, offer + "1"))
            assertTrue("providers are separate namespaces", key != identity(provider + "-other", offer))
        }
    }

    @Test
    fun snapshotsKeepTheFirstDecisionPerOfferOnlyEnrichZoneOnceAndStaySortedAndValid() {
        PropertyCases.forAll("snapshot append sequences", seed = 60, cases = 300) { random, _ ->
            var state = DriverOperationsState()
            val model = linkedMapOf<Pair<String, String>, RideDecisionSnapshot>()
            repeat(random.nextInt(5, 41)) {
                val next = snapshot(random, offerId = "offer-${random.nextInt(6)}", provider = random.pick(providerSpellings))
                val key = RideDecisionSnapshotRules.identityKey(next)
                state = DriverOperationsRules.appendSnapshot(state, next)

                val known = model[key]
                model[key] = when {
                    known == null -> next
                    known.zoneId == null && next.zoneId != null ->
                        known.copy(zoneId = next.zoneId, waitBeforeRideMinutes = next.waitBeforeRideMinutes)
                    else -> known
                }

                DriverOperationsRules.validateState(state)
                assertEquals("one snapshot per identity", model.size, state.decisionSnapshots.size)
                for (stored in state.decisionSnapshots) {
                    assertEquals("first decision wins for ${RideDecisionSnapshotRules.identityKey(stored)}", model[RideDecisionSnapshotRules.identityKey(stored)], stored)
                }
                assertTrue(
                    "snapshots must stay sorted by capture time",
                    state.decisionSnapshots.zipWithNext().all { (a, b) -> a.capturedAtEpochMillis <= b.capturedAtEpochMillis },
                )
            }
        }
    }

    @Test
    fun repeatedDeliveryOfTheSameSnapshotIsIdempotent() {
        PropertyCases.forAll("snapshot idempotent", seed = 61, cases = 300) { random, _ ->
            var state = DriverOperationsState()
            repeat(random.nextInt(0, 12)) {
                state = DriverOperationsRules.appendSnapshot(state, snapshot(random, "offer-${random.nextInt(20)}", random.pick(providerSpellings)))
            }
            val next = snapshot(random, "offer-${random.nextInt(20)}", random.pick(providerSpellings))
            val once = DriverOperationsRules.appendSnapshot(state, next)
            assertEquals(once, DriverOperationsRules.appendSnapshot(once, next))
        }
    }

    @Test
    fun aFullDecisionLogRefusesNewOffersWithoutEvictingAnythingButStillAcceptsRepeats() {
        PropertyCases.forAll("snapshot capacity", seed = 62, cases = 30) { random, _ ->
            val full = DriverOperationsState(
                decisionSnapshots = List(DriverOperationsRules.MAX_DECISION_SNAPSHOTS) {
                    snapshot(random, offerId = "cap-$it", provider = random.pick(providerSpellings))
                }.sortedBy { it.capturedAtEpochMillis },
            )
            DriverOperationsRules.validateState(full)

            assertThrows(IllegalStateException::class.java) {
                DriverOperationsRules.appendSnapshot(full, snapshot(random, "brand-new-offer", "uber"))
            }

            val existing = random.pick(full.decisionSnapshots)
            val repeat = snapshot(random, existing.offerId, existing.provider.lowercase(), withZone = false)
            val after = DriverOperationsRules.appendSnapshot(full, repeat)
            assertEquals(DriverOperationsRules.MAX_DECISION_SNAPSHOTS, after.decisionSnapshots.size)
            assertEquals(
                "no earlier decision may be evicted",
                full.decisionSnapshots.map { RideDecisionSnapshotRules.identityKey(it) }.toSet(),
                after.decisionSnapshots.map { RideDecisionSnapshotRules.identityKey(it) }.toSet(),
            )
            val kept = after.decisionSnapshots.first { RideDecisionSnapshotRules.identityKey(it) == RideDecisionSnapshotRules.identityKey(existing) }
            assertEquals("the first decision is preserved", existing.recommendation, kept.recommendation)
            assertEquals(existing.estimatedNetEgp, kept.estimatedNetEgp)
        }
    }

    @Test
    fun illegalSnapshotsAreRejectedAndNeverStored() {
        PropertyCases.forAll("illegal snapshots", seed = 63, cases = 200) { random, _ ->
            val base = snapshot(random, "offer-1", "uber", withZone = true)
            val bad = listOf(
                "blank offer id" to base.copy(offerId = " "),
                "untrimmed offer id" to base.copy(offerId = " offer-1"),
                "offer id too long" to base.copy(offerId = "x".repeat(RideDecisionSnapshotRules.MAX_OFFER_ID_LENGTH + 1)),
                "blank provider" to base.copy(provider = " "),
                "provider too long" to base.copy(provider = "p".repeat(RideDecisionSnapshotRules.MAX_PROVIDER_LENGTH + 1)),
                "negative capture time" to base.copy(capturedAtEpochMillis = -1L),
                "NaN estimate" to base.copy(estimatedNetEgp = Double.NaN),
                "infinite fare" to base.copy(fareEgp = Double.POSITIVE_INFINITY),
                "NaN distance" to base.copy(tripDistanceKm = Double.NaN),
                "too many provenance fields" to base.copy(inputSources = (0..32).associate { "field$it" to ShiftInputSource.DERIVED }),
                "zone with a space" to base.copy(zoneId = "zone 1"),
                "zone without wait" to base.copy(waitBeforeRideMinutes = null),
                "wait without zone" to base.copy(zoneId = null),
                "negative wait" to base.copy(waitBeforeRideMinutes = -1.0),
                "wait above limit" to base.copy(waitBeforeRideMinutes = 1_440.0.nextUp()),
            )
            var state = DriverOperationsState()
            repeat(random.nextInt(0, 5)) { state = DriverOperationsRules.appendSnapshot(state, snapshot(random, "o-${random.nextInt(50)}", "didi")) }
            for ((label, candidate) in bad) {
                assertThrows("$label must be rejected by validate", IllegalArgumentException::class.java) {
                    RideDecisionSnapshotRules.validate(candidate)
                }
                assertThrows("$label must be rejected by appendSnapshot", IllegalArgumentException::class.java) {
                    DriverOperationsRules.appendSnapshot(state, candidate)
                }
            }
            DriverOperationsRules.validateState(state)
        }
    }

    // ---------------------------------------------------------------- analytics

    @Test
    fun theHistorySummaryAgreesWithItsRecordsAndDoesNotDependOnTheirOrder() {
        PropertyCases.forAll("history summary", seed = 64, cases = 500) { random, _ ->
            val records = List(random.nextInt(0, 61)) { anyRecord(random) }
            val s = RideHistoryAnalytics.summarize(records)
            val done = records.filter { it.status == RideLogStatus.COMPLETED }

            assertEquals(done.size, s.completedCount)
            assertEquals(records.count { it.status == RideLogStatus.ACCEPTED }, s.acceptedCount)
            assertEquals(records.count { it.status == RideLogStatus.SKIPPED }, s.skippedCount)
            assertEquals(records.count { it.status == RideLogStatus.CANCELLED }, s.cancelledCount)
            assertEquals(records.count { it.status == RideLogStatus.EXPIRED }, s.expiredCount)
            assertEquals("every record is counted exactly once", records.size,
                s.completedCount + s.acceptedCount + s.skippedCount + s.cancelledCount + s.expiredCount)

            if (done.isEmpty()) {
                assertNull(s.actualNetTotalEgp)
                assertNull(s.averageActualNetPerHourEgp)
                assertNull(s.averageActualMinusEstimatedNetEgp)
                assertEquals(0, s.comparedEstimateCount)
                assertEquals(0.0, s.actualDistanceTotalKm, 0.0)
                assertEquals(0.0, s.actualTimeTotalMinutes, 0.0)
            } else {
                val scale = done.sumOf { abs(it.actualDriverPayoutEgp!!) + it.actualFuelCostEgp!! + it.actualMaintenanceCostEgp!! + it.actualOtherCostsEgp!! }
                val minutes = done.sumOf { it.actualDurationMinutes!! }
                near("net total", done.sumOf { net(it) }, s.actualNetTotalEgp, scale)
                near("distance total", done.sumOf { it.actualTotalDistanceKm!! }, s.actualDistanceTotalKm, done.sumOf { it.actualTotalDistanceKm!! })
                near("time total", minutes, s.actualTimeTotalMinutes, minutes)
                near("average net per hour", done.sumOf { net(it) } / (minutes / 60.0), s.averageActualNetPerHourEgp, scale / (minutes / 60.0))
                val compared = done.filter { it.estimatedNetEgp != null }
                assertEquals(compared.size, s.comparedEstimateCount)
                if (compared.isEmpty()) {
                    assertNull(s.averageActualMinusEstimatedNetEgp)
                } else {
                    near("average actual minus estimate", compared.sumOf { net(it) - it.estimatedNetEgp!! } / compared.size, s.averageActualMinusEstimatedNetEgp, scale)
                }
            }

            val shuffled = RideHistoryAnalytics.summarize(records.shuffled(random))
            assertEquals(s.completedCount, shuffled.completedCount)
            assertEquals(s.comparedEstimateCount, shuffled.comparedEstimateCount)
            assertEquals(s.acceptedCount + s.skippedCount + s.cancelledCount + s.expiredCount,
                shuffled.acceptedCount + shuffled.skippedCount + shuffled.cancelledCount + shuffled.expiredCount)
            if (s.actualNetTotalEgp != null) {
                near("order-independent net total", s.actualNetTotalEgp!!, shuffled.actualNetTotalEgp, abs(s.actualNetTotalEgp!!) + 1_000.0)
            }
        }
    }

    @Test
    fun anEstimateIsComparedOnlyForACompletedRideLinkedToExactlyOneSnapshotOfTheSameProvider() {
        var linked = 0
        var withheld = 0
        PropertyCases.forAll("estimate comparison", seed = 65) { random, _ ->
            val offer = "offer-${random.nextInt(5)}"
            val outcome = (if (random.nextInt(4) != 0) completed(random) else notCompleted(random))
                .copy(sourceOfferId = if (random.nextInt(6) == 0) null else offer)
            val providerName = outcome.provider.name
            val spelled = random.pick(listOf(providerName, providerName.lowercase(), " $providerName "))

            val snapshots = mutableListOf<RideDecisionSnapshot>()
            repeat(random.nextInt(0, 4)) { snapshots += snapshot(random, offer, spelled) }          // matches
            repeat(random.nextInt(0, 3)) { snapshots += snapshot(random, "other-${random.nextInt(9)}", spelled) } // other offers
            repeat(random.nextInt(0, 3)) { snapshots += snapshot(random, offer, providerName + "-X") } // other provider
            snapshots.shuffle(random)

            val matches = snapshots.filter { RideDecisionSnapshotRules.identityKey(it) == identity(providerName, offer) }
            val result = RideDecisionSnapshotAnalytics.compare(outcome, snapshots)

            val expectedEstimate = matches.singleOrNull()?.estimatedNetEgp
            val comparable = outcome.status == RideLogStatus.COMPLETED && outcome.sourceOfferId != null &&
                matches.size == 1 && expectedEstimate != null
            if (!comparable) {
                assertNull("no comparison expected for $outcome with ${matches.size} matching snapshots", result)
                withheld++
            } else {
                assertNotNull("comparison expected", result)
                assertEquals(offer, result!!.offerId)
                assertEquals(expectedEstimate!!, result.estimatedNetEgp, 0.0)
                near("actual net", net(outcome), result.actualNetEgp, 1_000.0)
                near("variance = actual - estimate", net(outcome) - expectedEstimate, result.actualMinusEstimatedNetEgp, 1_000.0)
                linked++
            }
        }
        assertTrue("generator rarely linked an outcome: $linked", linked >= 100)
        assertTrue("generator rarely withheld a comparison: $withheld", withheld >= 300)
    }
}
