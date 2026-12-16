package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.operations.DriverOperationsRules
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class ZonePerformanceIntelligenceEngineTest {
    private fun ride(
        zone: String? = "nasr-city",
        net: Double = 120.0,
        durationMinutes: Double = 30.0,
        waitMinutes: Double? = 30.0,
        recordedAt: Long = 1_000L,
        sourceOfferId: String? = null,
    ): RideHistoryRecord {
        val fuelCost = if (net < 0.0) 30.0 else 1.0
        return RideHistoryRecord(
            id = UUID.randomUUID().toString(),
            provider = RideLogProvider.UBER,
            status = RideLogStatus.COMPLETED,
            recordedAtEpochMillis = recordedAt,
            actualDriverPayoutEgp = net + fuelCost + 2.0,
            actualTotalDistanceKm = 10.0,
            actualDurationMinutes = durationMinutes,
            actualFuelCostEgp = fuelCost,
            actualMaintenanceCostEgp = 1.0,
            actualOtherCostsEgp = 1.0,
            sourceOfferId = sourceOfferId,
            zoneId = zone,
            waitBeforeRideMinutes = if (zone == null) null else waitMinutes,
        )
    }

    @Test
    fun hourlyRateIncludesRecordedSearchWait() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            listOf(ride(net = 120.0, durationMinutes = 30.0, waitMinutes = 30.0)),
        )
        assertEquals(120.0, report.zones.single().medianNetPerHourEgp!!, 0.0001)
        assertEquals(12.0, report.zones.single().medianNetPerKmEgp!!, 0.0001)
        assertEquals(30.0, report.zones.single().medianWaitBeforeRideMinutes!!, 0.0001)
    }

    @Test
    fun completedRidesWithoutZoneAreCountedButNeverAssignedToAnArea() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            listOf(ride(zone = null), ride(zone = "nasr-city")),
        )
        assertEquals(2, report.completedRideCount)
        assertEquals(1, report.taggedCompletedRideCount)
        assertEquals(1, report.untaggedCompletedRideCount)
        assertEquals("nasr-city", report.zones.single().zoneId)
    }

    @Test
    fun onlyFiveRecentNonNegativeSamplesCanBecomeLiveEstimate() {
        val four = ZonePerformanceIntelligenceEngine.analyze(
            (1..4).map { ride(recordedAt = it * 1_000L) },
        )
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                four.zones.single(), nowEpochMillis = 4_000L,
            ),
        )

        val five = ZonePerformanceIntelligenceEngine.analyze(
            (1..5).map { ride(recordedAt = it * 1_000L) },
        )
        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            five.zones.single(), nowEpochMillis = 5_000L,
        )
        assertEquals(5, estimate?.sampleCount)
        assertEquals("nasr-city", estimate?.zoneId)
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                five.zones.single(), nowEpochMillis = 20_000L, maximumAgeMillis = 1_000L,
            ),
        )
    }

    @Test
    fun exactOfferTimestampIsUsedInsteadOfDelayedJournalTimestamp() {
        val record = ride(recordedAt = 100_000L, sourceOfferId = "offer-area-1")
        val snapshot = com.mosaabai.fleetcommander.operations.RideDecisionSnapshot(
            offerId = "offer-area-1",
            provider = "UBER",
            capturedAtEpochMillis = 5_000L,
            recommendation = com.mosaabai.fleetcommander.shift.ShiftRecommendation.ACCEPT,
            estimatedNetEgp = 120.0,
            estimatedNetPerHourEgp = 120.0,
            estimatedNetPerKmEgp = 12.0,
            totalDistanceKm = 10.0,
            fareEgp = 123.0,
            fareBasis = "DRIVER_PAYOUT_AFTER_PLATFORM_FEE",
            commissionPercent = null,
            pickupDistanceKm = 1.0,
            tripDistanceKm = 9.0,
            emptyReturnDistanceKm = 0.0,
            durationMinutes = 30.0,
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 17.0,
            maintenanceCostEgpPerKm = 1.0,
            otherCostEgp = 0.0,
            inputSources = emptyMap(),
            zoneId = "nasr-city",
            waitBeforeRideMinutes = 30.0,
        )
        val report = ZonePerformanceIntelligenceEngine.analyze(listOf(record), listOf(snapshot))
        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            report.zones.single(), nowEpochMillis = 10_000L, minimumSamples = 1,
        )
        assertEquals(5_000L, estimate?.observedAtEpochMillis)

        // An offer ID collision across providers must not borrow another platform's timestamp.
        val mismatchedProviderReport = ZonePerformanceIntelligenceEngine.analyze(
            listOf(record),
            listOf(snapshot.copy(provider = "DIDI")),
        )
        assertEquals(
            100_000L,
            mismatchedProviderReport.zones.single().mostRecentObservedAtEpochMillis,
        )
    }

    @Test
    fun identicalOfferIdsAcrossProvidersUseTheirOwnObservationTimestamps() {
        val record = ride(recordedAt = 100_000L, sourceOfferId = "shared")
        val originalSnapshot = com.mosaabai.fleetcommander.operations.RideDecisionSnapshot(
            offerId = "shared",
            provider = "UBER",
            capturedAtEpochMillis = 5_000L,
            recommendation = ShiftRecommendation.ACCEPT,
            estimatedNetEgp = 120.0,
            estimatedNetPerHourEgp = 120.0,
            estimatedNetPerKmEgp = 12.0,
            totalDistanceKm = 10.0,
            fareEgp = 123.0,
            fareBasis = "DRIVER_PAYOUT_AFTER_PLATFORM_FEE",
            commissionPercent = null,
            pickupDistanceKm = 1.0,
            tripDistanceKm = 9.0,
            emptyReturnDistanceKm = 0.0,
            durationMinutes = 30.0,
            fuelConsumptionLitersPer100Km = 8.0,
            fuelPriceEgpPerLiter = 17.0,
            maintenanceCostEgpPerKm = 1.0,
            otherCostEgp = 0.0,
            inputSources = emptyMap(),
            zoneId = "nasr-city",
            waitBeforeRideMinutes = 30.0,
        )
        val didiRecord = record.copy(
            id = UUID.randomUUID().toString(),
            provider = RideLogProvider.DIDI,
        )
        val didiSnapshot = originalSnapshot.copy(provider = "DIDI", capturedAtEpochMillis = 7_000L)

        val report = ZonePerformanceIntelligenceEngine.analyze(
            records = listOf(record, didiRecord),
            decisionSnapshots = listOf(originalSnapshot, didiSnapshot),
        )

        assertEquals(2, report.zones.single().completedSampleCount)
        assertEquals(
            setOf(5_000L, 7_000L),
            report.zones.single().observations.map { it.observedAtEpochMillis }.toSet(),
        )
        assertEquals(7_000L, report.zones.single().mostRecentObservedAtEpochMillis)
    }

    @Test
    fun oldSamplesCannotBeMadeFreshByOneRecentRide() {
        val oldSamples = (1..4).map {
            ride(net = 500.0, recordedAt = it * 1_000L)
        }
        val recentSample = ride(net = 60.0, recordedAt = 999_000L)
        val report = ZonePerformanceIntelligenceEngine.analyze(oldSamples + recentSample)
        val metrics = report.zones.single()

        assertEquals(5, metrics.completedSampleCount)
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                metrics,
                nowEpochMillis = 1_000_000L,
            ),
        )
        val recentOnly = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            metrics,
            nowEpochMillis = 1_000_000L,
            minimumSamples = 1,
        )
        assertEquals(1, recentOnly?.sampleCount)
        assertEquals(60.0, recentOnly?.realizedNetPerHourEgp!!, 0.0001)
    }

    @Test
    fun negativeIndividualSamplesCountTowardLiveMinimumAsActualOutcomes() {
        val rides = (1..4).map { ride(net = 120.0, recordedAt = it * 1_000L) } +
            ride(net = -20.0, recordedAt = 5_000L)
        val report = ZonePerformanceIntelligenceEngine.analyze(rides)

        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            report.zones.single(),
            nowEpochMillis = 5_000L,
        )
        assertEquals(5, estimate?.sampleCount)
        // Median remains 120, but the loss is retained in the eligible evidence cohort.
        assertEquals(120.0, estimate?.realizedNetPerHourEgp!!, 0.0001)
    }

    @Test
    fun futureEvidenceIsNotUsedForLiveGuidance() {
        val report = ZonePerformanceIntelligenceEngine.analyze(listOf(ride(recordedAt = 5_000L)))
        assertNull(
            ZonePerformanceIntelligenceEngine.toLiveEstimate(
                report.zones.single(), nowEpochMillis = 4_000L, minimumSamples = 1,
            ),
        )
    }

    @Test
    fun bestAlternativeExcludesCurrentZoneAndRanksByMedianHourlyNet() {
        val rides = buildList {
            repeat(5) { add(ride(zone = "current", net = 60.0, recordedAt = 1_000L + it)) }
            repeat(5) { add(ride(zone = "better-km", net = 100.0, recordedAt = 2_000L + it)) }
            repeat(5) { add(ride(zone = "best-hour", net = 180.0, recordedAt = 3_000L + it)) }
        }.map { record ->
            if (record.zoneId == "better-km") record.copy(actualTotalDistanceKm = 5.0) else record
        }
        val report = ZonePerformanceIntelligenceEngine.analyze(rides)
        val selected = ZonePerformanceIntelligenceEngine.bestAlternative(
            report, currentZoneId = "current", nowEpochMillis = 4_000L,
        )
        assertEquals("best-hour", selected?.zoneId)
        assertFalse(selected?.zoneId == "current")
    }

    @Test
    fun negativeZoneProfitabilityIsPassedIntoLiveDecisionEngineAsLossEvidence() {
        val report = ZonePerformanceIntelligenceEngine.analyze(
            (1..5).map { ride(net = -20.0, recordedAt = it * 1_000L) },
        )
        assertTrue(report.zones.single().medianNetPerHourEgp!! < 0.0)
        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(
            report.zones.single(), nowEpochMillis = 5_000L,
        )
        assertEquals(5, estimate?.sampleCount)
        assertEquals(-20.0, estimate?.realizedNetPerHourEgp!!, 0.0001)
        assertEquals(-2.0, estimate.realizedNetPerKmEgp, 0.0001)
    }

    @Test
    fun zoneIdsAndWaitTimeMustBeValidAndProvidedTogether() {
        val invalidZone = runCatching {
            DriverOperationsRules.validateRecord(ride(zone = "nasr city"))
        }.exceptionOrNull()
        val missingWait = runCatching {
            DriverOperationsRules.validateRecord(ride().copy(waitBeforeRideMinutes = null))
        }.exceptionOrNull()
        assertTrue(invalidZone is IllegalArgumentException)
        assertTrue(missingWait is IllegalArgumentException)
    }


    private val operatingNow = 1_800_000_000_000L

    private fun operatingWindow(
        zone: String = "nasr-city",
        net: Double = 120.0,
        minutes: Double = 1.0,
        kilometers: Double = 20.0,
        ageMinutes: Long = 5L,
        id: String = UUID.randomUUID().toString(),
    ) = com.mosaabai.fleetcommander.operations.ZoneOperatingSample(
        id = id,
        zoneId = zone,
        observedAtEpochMillis = operatingNow - ageMinutes * 60_000L,
        recordedAtEpochMillis = operatingNow - ageMinutes * 60_000L + 1_000L,
        actualNetEgp = net,
        operatingMinutes = minutes,
        operatingKilometers = kilometers,
    )

    @Test
    fun operatingWindowsCanFeedTheExistingLiveEstimateWithoutRideMetrics() {
        val windows = listOf(
            operatingWindow(net = 80.0, minutes = 10.0, ageMinutes = 46L),
            operatingWindow(net = 100.0, minutes = 10.0, ageMinutes = 36L),
            operatingWindow(net = 120.0, minutes = 10.0, ageMinutes = 26L),
            operatingWindow(net = 140.0, minutes = 10.0, ageMinutes = 16L),
            operatingWindow(net = 160.0, minutes = 10.0, ageMinutes = 6L),
        )
        val report = ZonePerformanceIntelligenceEngine.analyze(
            records = emptyList(),
            operatingSamples = windows,
        )
        val zone = report.zones.single()

        assertEquals(0, zone.completedSampleCount)
        assertEquals(5, zone.operatingWindowSampleCount)
        assertNull(zone.medianNetPerHourEgp)
        assertNull(zone.medianWaitBeforeRideMinutes)
        assertEquals(720.0, zone.medianOperatingWindowNetPerHourEgp!!, 0.0001)

        val estimate = ZonePerformanceIntelligenceEngine.toLiveEstimate(zone, operatingNow)
        assertEquals(ZonePerformanceEvidenceSource.OPERATING_WINDOWS, estimate?.evidenceSource)
        assertEquals(5, estimate?.sampleCount)
        assertEquals(720.0, estimate?.realizedNetPerHourEgp!!, 0.0001)
        assertEquals(6.0, estimate.realizedNetPerKmEgp, 0.0001)
    }

    @Test
    fun rideAndOperatingWindowCohortsAreNeverCombinedToReachMinimum() {
        val rides = (1..4).map { ride(recordedAt = operatingNow - it * 1_000L) }
        val windows = (1..4).map { operatingWindow(ageMinutes = it.toLong()) }
        val report = ZonePerformanceIntelligenceEngine.analyze(
            records = rides,
            operatingSamples = windows,
        )
        assertEquals(4, report.zones.single().completedSampleCount)
        assertEquals(4, report.zones.single().operatingWindowSampleCount)
        assertNull(ZonePerformanceIntelligenceEngine.toLiveEstimate(report.zones.single(), operatingNow))
    }

    @Test
    fun freshCompleteWindowsTakePrecedenceAndStaleWindowsFallBackToFreshRides() {
        val rides = (1..5).map { ride(recordedAt = operatingNow - it * 1_000L) }
        val recentWindowAges = listOf(245L, 185L, 125L, 65L, 5L)
        val windows = recentWindowAges.map { age ->
            operatingWindow(net = 240.0, minutes = 60.0, ageMinutes = age)
        }
        val report = ZonePerformanceIntelligenceEngine.analyze(rides, operatingSamples = windows)
        val preferred = ZonePerformanceIntelligenceEngine.toLiveEstimate(report.zones.single(), operatingNow)
        assertEquals(ZonePerformanceEvidenceSource.OPERATING_WINDOWS, preferred?.evidenceSource)
        assertEquals(240.0, preferred?.realizedNetPerHourEgp!!, 0.0001)

        val staleWindowAges = listOf(270L, 210L, 150L, 90L, 30L)
        val staleWindows = staleWindowAges.map { age ->
            operatingWindow(net = 400.0, minutes = 60.0, ageMinutes = age)
        }
        val fallbackReport = ZonePerformanceIntelligenceEngine.analyze(rides, operatingSamples = staleWindows)
        val fallback = ZonePerformanceIntelligenceEngine.toLiveEstimate(fallbackReport.zones.single(), operatingNow)
        assertEquals(ZonePerformanceEvidenceSource.COMPLETED_RIDES, fallback?.evidenceSource)
        assertEquals(5, fallback?.sampleCount)
    }

    @Test
    fun malformedAndDuplicateWindowsAreExcludedAndFutureWindowsAreNotLiveEvidence() {
        val duplicate = operatingWindow(ageMinutes = 1L)
        val invalid = operatingWindow(ageMinutes = 2L).copy(operatingMinutes = 0.0)
        val future = operatingWindow(ageMinutes = -5L)
        val valid = (1..3).map { operatingWindow(ageMinutes = (it + 3).toLong()) }
        val report = ZonePerformanceIntelligenceEngine.analyze(
            records = emptyList(),
            operatingSamples = listOf(duplicate, duplicate, invalid, future) + valid,
        )
        assertEquals(5, report.acceptedOperatingWindowSampleCount)
        assertEquals(2, report.excludedOperatingWindowSampleCount)
        assertNull(ZonePerformanceIntelligenceEngine.toLiveEstimate(report.zones.single(), operatingNow))
    }

    @Test
    fun overlappingLegacyWindowsAreExcludedBeforeTheFiveSampleMinimum() {
        val newestLongWindow = operatingWindow(minutes = 60.0, ageMinutes = 1L)
        val olderOverlappingWindow = operatingWindow(minutes = 60.0, ageMinutes = 10L)
        val disjointOlderWindows = listOf(
            operatingWindow(ageMinutes = 62L),
            operatingWindow(ageMinutes = 64L),
            operatingWindow(ageMinutes = 66L),
        )
        val report = ZonePerformanceIntelligenceEngine.analyze(
            records = emptyList(),
            operatingSamples = listOf(olderOverlappingWindow, newestLongWindow) + disjointOlderWindows,
        )

        assertEquals(4, report.acceptedOperatingWindowSampleCount)
        assertEquals(1, report.excludedOperatingWindowSampleCount)
        assertNull(ZonePerformanceIntelligenceEngine.toLiveEstimate(report.zones.single(), operatingNow))
    }
}
