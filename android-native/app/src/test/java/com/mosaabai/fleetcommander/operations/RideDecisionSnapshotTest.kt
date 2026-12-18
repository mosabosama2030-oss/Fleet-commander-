package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.shift.ShiftDecisionAssessment
import com.mosaabai.fleetcommander.shift.ShiftDecisionInput
import com.mosaabai.fleetcommander.shift.ShiftDecisionStatus
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.SourcedValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class RideDecisionSnapshotTest {
    private fun input() = ShiftDecisionInput(
        fareEgp = SourcedValue(200.0, ShiftInputSource.NOTIFICATION),
        fareBasis = SourcedValue(ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, ShiftInputSource.MANUAL_ENTRY),
        commissionPercent = SourcedValue(null, null),
        pickupDistanceKm = SourcedValue(3.0, ShiftInputSource.MANUAL_ENTRY),
        tripDistanceKm = SourcedValue(10.0, ShiftInputSource.MANUAL_ENTRY),
        emptyReturnDistanceKm = SourcedValue(2.0, ShiftInputSource.MANUAL_ENTRY),
        totalDurationMinutes = SourcedValue(40.0, ShiftInputSource.MANUAL_ENTRY),
        fuelConsumptionLitersPer100Km = SourcedValue(8.0, ShiftInputSource.VEHICLE_PROFILE),
        fuelPriceEgpPerLiter = SourcedValue(17.0, ShiftInputSource.VEHICLE_PROFILE),
        maintenanceCostEgpPerKm = SourcedValue(1.5, ShiftInputSource.VEHICLE_PROFILE),
        otherCostEgp = SourcedValue(5.0, ShiftInputSource.MANUAL_ENTRY),
        minimumNetPerHourEgp = SourcedValue(180.0, ShiftInputSource.VEHICLE_PROFILE),
        minimumNetPerKmEgp = SourcedValue(7.0, ShiftInputSource.VEHICLE_PROFILE),
    )

    private fun assessment(net: Double? = 120.0) = ShiftDecisionAssessment(
        status = if (net == null) ShiftDecisionStatus.NEEDS_DATA else ShiftDecisionStatus.READY,
        recommendation = if (net == null) ShiftRecommendation.NEEDS_DATA else ShiftRecommendation.ACCEPT,
        netEgp = net,
        totalDistanceKm = 15.0,
        netPerHourEgp = net?.times(1.5),
        netPerKmEgp = net?.div(15.0),
        provenance = mapOf(
            "fareEgp" to ShiftInputSource.NOTIFICATION,
            "tripDistanceKm" to ShiftInputSource.MANUAL_ENTRY,
        ),
    )

    private fun snapshot(
        offerId: String = "offer-1",
        net: Double? = 120.0,
        provider: String = "UBER",
    ) = RideDecisionSnapshot.capture(offerId, provider, 1_000L, input(), assessment(net))

    private fun completedOutcome(offerId: String? = "offer-1") = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = RideLogProvider.UBER,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = 2_000L,
        actualDriverPayoutEgp = 180.0,
        actualTotalDistanceKm = 15.0,
        actualDurationMinutes = 45.0,
        actualFuelCostEgp = 20.0,
        actualMaintenanceCostEgp = 20.0,
        actualOtherCostsEgp = 10.0,
        sourceOfferId = offerId,
    )

    @Test
    fun captureKeepsExactDecisionValuesAndProvenance() {
        val captured = snapshot()
        assertEquals("offer-1", captured.offerId)
        assertEquals(120.0, captured.estimatedNetEgp!!, 0.0001)
        assertEquals(ShiftRecommendation.ACCEPT, captured.recommendation)
        assertEquals(ShiftInputSource.VEHICLE_PROFILE, input().fuelPriceEgpPerLiter.source)
        assertEquals(ShiftInputSource.NOTIFICATION, captured.inputSources["fareEgp"])
        assertEquals("DRIVER_PAYOUT_AFTER_PLATFORM_FEE", captured.fareBasis)
    }

    @Test
    fun captureRetainsCoarseZoneAndSearchWaitTogether() {
        val captured = RideDecisionSnapshot.capture(
            offerId = "offer-1",
            provider = "UBER",
            capturedAtEpochMillis = 1_000L,
            input = input(),
            assessment = assessment(),
            zoneId = "882a107289fffff",
            waitBeforeRideMinutes = 12.5,
        )
        assertEquals("882a107289fffff", captured.zoneId)
        assertEquals(12.5, captured.waitBeforeRideMinutes!!, 0.0001)
    }

    @Test
    fun zoneMetadataMustBePresentAsACompletePair() {
        val missingWait = runCatching {
            RideDecisionSnapshotRules.validate(snapshot().copy(zoneId = "882a107289fffff"))
        }.exceptionOrNull()
        val missingZone = runCatching {
            RideDecisionSnapshotRules.validate(snapshot().copy(waitBeforeRideMinutes = 5.0))
        }.exceptionOrNull()
        val invalidWait = runCatching {
            RideDecisionSnapshotRules.validate(
                snapshot().copy(zoneId = "882a107289fffff", waitBeforeRideMinutes = Double.NaN),
            )
        }.exceptionOrNull()
        assertTrue(missingWait is IllegalArgumentException)
        assertTrue(missingZone is IllegalArgumentException)
        assertTrue(invalidWait is IllegalArgumentException)
    }

    @Test
    fun laterFreshZoneEvidenceEnrichesButDoesNotRewriteTheFirstDecision() {
        val first = snapshot()
        val state = DriverOperationsRules.appendSnapshot(DriverOperationsState(), first)
        val later = first.copy(
            capturedAtEpochMillis = 2_000L,
            estimatedNetEgp = 999.0,
            zoneId = "882a107289fffff",
            waitBeforeRideMinutes = 9.0,
        )
        val enriched = DriverOperationsRules.appendSnapshot(state, later)
        assertEquals(1, enriched.decisionSnapshots.size)
        assertEquals(120.0, enriched.decisionSnapshots.single().estimatedNetEgp!!, 0.0001)
        assertEquals(1_000L, enriched.decisionSnapshots.single().capturedAtEpochMillis)
        assertEquals("882a107289fffff", enriched.decisionSnapshots.single().zoneId)
        assertEquals(9.0, enriched.decisionSnapshots.single().waitBeforeRideMinutes!!, 0.0001)
    }

    @Test
    fun invalidSnapshotIdentifiersAndNonFiniteValuesAreRejected() {
        val blank = runCatching { RideDecisionSnapshotRules.validate(snapshot("  ")) }.exceptionOrNull()
        val tooLong = runCatching { RideDecisionSnapshotRules.validate(snapshot("x".repeat(129))) }.exceptionOrNull()
        val nonFinite = runCatching {
            RideDecisionSnapshotRules.validate(snapshot().copy(estimatedNetEgp = Double.NaN))
        }.exceptionOrNull()
        assertTrue(blank is IllegalArgumentException)
        assertTrue(tooLong is IllegalArgumentException)
        assertTrue(nonFinite is IllegalArgumentException)
    }

    @Test
    fun exactLinkedCompletedOutcomeProducesEstimateVariance() {
        val comparison = RideDecisionSnapshotAnalytics.compare(
            completedOutcome(),
            listOf(snapshot()),
        )
        assertEquals(130.0, comparison!!.actualNetEgp, 0.0001)
        assertEquals(120.0, comparison.estimatedNetEgp, 0.0001)
        assertEquals(10.0, comparison.actualMinusEstimatedNetEgp, 0.0001)
    }

    @Test
    fun skippedUnlinkedOrAmbiguouslyLinkedOutcomesDoNotProduceComparison() {
        val skipped = completedOutcome().copy(status = RideLogStatus.SKIPPED)
        assertNull(RideDecisionSnapshotAnalytics.compare(skipped, listOf(snapshot())))
        assertNull(RideDecisionSnapshotAnalytics.compare(completedOutcome(null), listOf(snapshot())))
        assertNull(RideDecisionSnapshotAnalytics.compare(completedOutcome(), listOf(snapshot(), snapshot())))
    }

    @Test
    fun comparisonIgnoresSameIdSnapshotsFromOtherProviders() {
        val comparison = RideDecisionSnapshotAnalytics.compare(
            completedOutcome(),
            listOf(
                snapshot(offerId = "offer-1", net = 120.0, provider = "UBER"),
                snapshot(offerId = "offer-1", net = 999.0, provider = "DIDI"),
            ),
        )

        assertEquals(120.0, comparison?.estimatedNetEgp!!, 0.0001)
    }

    @Test
    fun missingEstimateOrIncompleteActualsDoNotProduceComparison() {
        assertNull(
            RideDecisionSnapshotAnalytics.compare(
                completedOutcome(),
                listOf(snapshot(net = null)),
            ),
        )
        assertNull(
            RideDecisionSnapshotAnalytics.compare(
                completedOutcome().copy(actualOtherCostsEgp = null),
                listOf(snapshot()),
            ),
        )
    }

    @Test
    fun decisionSnapshotsAreUniqueAndFirstCaptureWins() {
        val original = snapshot()
        val state = DriverOperationsRules.appendSnapshot(DriverOperationsState(), original)
        val repeated = DriverOperationsRules.appendSnapshot(
            state,
            original.copy(estimatedNetEgp = 999.0, capturedAtEpochMillis = 9_999L),
        )
        assertEquals(1, repeated.decisionSnapshots.size)
        assertEquals(120.0, repeated.decisionSnapshots.single().estimatedNetEgp!!, 0.0001)
        assertEquals(1_000L, repeated.decisionSnapshots.single().capturedAtEpochMillis)
    }

    @Test
    fun providerNamesScopeSnapshotIdentityAndFirstCaptureIsPreservedPerProvider() {
        val uber = snapshot(offerId = "shared", net = 120.0, provider = "UBER")
        val didi = snapshot(offerId = "shared", net = 80.0, provider = "DIDI")
        val first = DriverOperationsRules.appendSnapshot(DriverOperationsState(), uber)
        val both = DriverOperationsRules.appendSnapshot(first, didi)
        val repeatedUber = DriverOperationsRules.appendSnapshot(
            both,
            uber.copy(capturedAtEpochMillis = 9_999L, estimatedNetEgp = 999.0),
        )

        assertEquals(2, repeatedUber.decisionSnapshots.size)
        assertEquals(
            120.0,
            repeatedUber.decisionSnapshots.single { it.provider == "UBER" }.estimatedNetEgp!!,
            0.0001,
        )
        assertEquals(
            80.0,
            repeatedUber.decisionSnapshots.single { it.provider == "DIDI" }.estimatedNetEgp!!,
            0.0001,
        )
        DriverOperationsRules.validateState(repeatedUber)
    }

    @Test
    fun stateValidationRejectsDuplicateDecisionSnapshotProviderOfferIdentity() {
        val original = snapshot()
        val invalid = DriverOperationsState(
            decisionSnapshots = listOf(original, original.copy(capturedAtEpochMillis = 2_000L)),
        )
        val error = runCatching { DriverOperationsRules.validateState(invalid) }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun snapshotAppendRejectsCapacityOverflowWithoutEvictingOlderDecisions() {
        val state = (0 until DriverOperationsRules.MAX_DECISION_SNAPSHOTS).fold(
            DriverOperationsState(),
        ) { currentState, index ->
            DriverOperationsRules.appendSnapshot(
                currentState,
                snapshot(offerId = "offer-$index").copy(capturedAtEpochMillis = index.toLong()),
            )
        }
        val rejected = runCatching {
            DriverOperationsRules.appendSnapshot(
                state,
                snapshot(offerId = "offer-new").copy(capturedAtEpochMillis = 10_000L),
            )
        }.exceptionOrNull()
        assertTrue(rejected is IllegalStateException)
        assertEquals(DriverOperationsRules.MAX_DECISION_SNAPSHOTS, state.decisionSnapshots.size)
        assertTrue(state.decisionSnapshots.any { it.offerId == "offer-0" })
        assertFalse(state.decisionSnapshots.any { it.offerId == "offer-new" })
    }

    @Test
    fun pendingDecisionForAnotherOfferOrProviderIsDisplaced() {
        val pending = snapshot(offerId = "offer-1", provider = "UBER")

        assertNull(RideDecisionSnapshotRules.displacedBy(null, pending))
        assertEquals(
            pending,
            RideDecisionSnapshotRules.displacedBy(pending, snapshot(offerId = "offer-2", provider = "UBER")),
        )
        assertEquals(
            pending,
            RideDecisionSnapshotRules.displacedBy(pending, snapshot(offerId = "offer-1", provider = "DIDI")),
        )
    }

    @Test
    fun changedInputsForTheSameOfferDoNotDisplaceThePendingDecision() {
        val pending = snapshot(offerId = "offer-1", net = 3.0)
        val corrected = snapshot(offerId = "offer-1", net = 35.0)

        assertNull(RideDecisionSnapshotRules.displacedBy(pending, corrected))
        assertNull(RideDecisionSnapshotRules.displacedBy(pending, snapshot(offerId = " offer-1".trim(), net = 3.0)))
    }

}
