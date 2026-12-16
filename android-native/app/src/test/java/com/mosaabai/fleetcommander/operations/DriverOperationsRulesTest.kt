package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.UUID

class DriverOperationsRulesTest {
    private fun profile() = VehicleOperatingProfile(
        fuelConsumptionLitersPer100Km = 8.5,
        fuelPriceEgpPerLiter = 17.0,
        maintenanceCostEgpPerKm = 1.5,
        minimumNetPerHourEgp = 180.0,
        minimumNetPerKmEgp = 7.0,
        updatedAtEpochMillis = 100L,
    )

    private fun completedRide(
        payout: Double? = 180.0,
        distance: Double? = 14.0,
        minutes: Double? = 45.0,
        fuel: Double? = 25.0,
        maintenance: Double? = 21.0,
        other: Double? = 4.0,
    ) = RideHistoryRecord(
        id = UUID.randomUUID().toString(),
        provider = RideLogProvider.UBER,
        status = RideLogStatus.COMPLETED,
        recordedAtEpochMillis = 200L,
        estimatedFareEgp = 220.0,
        estimatedNetEgp = 120.0,
        actualDriverPayoutEgp = payout,
        actualTotalDistanceKm = distance,
        actualDurationMinutes = minutes,
        actualFuelCostEgp = fuel,
        actualMaintenanceCostEgp = maintenance,
        actualOtherCostsEgp = other,
    )

    @Test
    fun validVehicleProfileIsAcceptedAndMissingValuesStayNull() {
        val candidate = profile().copy(fuelPriceEgpPerLiter = null)
        DriverOperationsRules.validateProfile(candidate)
        assertNull(candidate.fuelPriceEgpPerLiter)
    }

    @Test
    fun zeroFuelPriceIsRejected() {
        val error = runCatching {
            DriverOperationsRules.validateProfile(profile().copy(fuelPriceEgpPerLiter = 0.0))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun impossibleFuelConsumptionIsRejected() {
        val error = runCatching {
            DriverOperationsRules.validateProfile(profile().copy(fuelConsumptionLitersPer100Km = 80.0))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun completedRideActualNetSeparatesPayoutFromCosts() {
        val record = completedRide()
        DriverOperationsRules.validateRecord(record)
        assertEquals(130.0, record.actualNetEgpOrNull()!!, 0.0001)
    }

    @Test
    fun incompleteCompletedRideIsRejected() {
        val error = runCatching {
            DriverOperationsRules.validateRecord(completedRide(fuel = null))
        }.exceptionOrNull()
        assertTrue(error is IllegalArgumentException)
    }

    @Test
    fun implausibleManualAmountsAndDistanceAreRejected() {
        val largeDistance = runCatching {
            DriverOperationsRules.validateRecord(completedRide(distance = 20_000.0))
        }.exceptionOrNull()
        val largePayout = runCatching {
            DriverOperationsRules.validateRecord(completedRide(payout = 2_000_000.0))
        }.exceptionOrNull()

        assertTrue(largeDistance is IllegalArgumentException)
        assertTrue(largePayout is IllegalArgumentException)
    }


    @Test
    fun zoneOperatingSamplesRequireRealWindowEndAndBoundedValues() {
        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = "Nasr-City",
            recordedAtEpochMillis = 20_000L,
            observedAtEpochMillis = 19_000L,
            actualNetEgp = -25.0,
            operatingMinutes = 45.0,
            operatingKilometers = 12.0,
        )
        ZoneOperatingSampleRules.validate(sample)
        assertTrue(sample.actualNetEgp < 0.0)

        val futureWindow = runCatching {
            ZoneOperatingSampleRules.validate(sample.copy(observedAtEpochMillis = 21_000L))
        }.exceptionOrNull()
        val nonFinite = runCatching {
            ZoneOperatingSampleRules.validate(sample.copy(actualNetEgp = Double.POSITIVE_INFINITY))
        }.exceptionOrNull()
        assertTrue(futureWindow is IllegalArgumentException)
        assertTrue(nonFinite is IllegalArgumentException)
    }

    @Test
    fun zoneOperatingSampleClockParserRejectsImpossibleAndMalformedTimes() {
        assertTrue(ZoneOperatingSampleRules.parseObservedAtEpochMillis("2026-12-16 10:30") != null)
        assertNull(ZoneOperatingSampleRules.parseObservedAtEpochMillis("2026-02-30 10:30"))
        assertNull(ZoneOperatingSampleRules.parseObservedAtEpochMillis("16/12/2026 10:30"))
        assertNull(ZoneOperatingSampleRules.parseObservedAtEpochMillis("2026-12-16 25:30"))
    }

    @Test
    fun zoneOperatingSampleAppendRejectsDuplicatesAndPreservesAtCapacity() {
        val sample = ZoneOperatingSample(
            id = UUID.randomUUID().toString(),
            zoneId = "Nasr-City",
            recordedAtEpochMillis = 20_000L,
            observedAtEpochMillis = 19_000L,
            actualNetEgp = 80.0,
            operatingMinutes = 45.0,
            operatingKilometers = 12.0,
        )
        val first = DriverOperationsRules.appendZoneOperatingSample(DriverOperationsState(), sample)
        assertEquals(sample, first.zoneOperatingSamples.single())
        assertTrue(runCatching {
            DriverOperationsRules.appendZoneOperatingSample(first, sample)
        }.isFailure)

        val full = DriverOperationsState(
            zoneOperatingSamples = (0 until DriverOperationsRules.MAX_ZONE_OPERATING_SAMPLES).map { index ->
                sample.copy(
                    id = UUID.randomUUID().toString(),
                    recordedAtEpochMillis = 20_000L + index,
                    observedAtEpochMillis = 19_000L + index,
                )
            },
        )
        assertTrue(runCatching {
            DriverOperationsRules.appendZoneOperatingSample(full, sample.copy(
                id = UUID.randomUUID().toString(),
                recordedAtEpochMillis = 30_000L,
                observedAtEpochMillis = 29_000L,
            ))
        }.isFailure)
        assertEquals(DriverOperationsRules.MAX_ZONE_OPERATING_SAMPLES, full.zoneOperatingSamples.size)
    }

    @Test
    fun nonCompletedRideDoesNotClaimActualNet() {
        val record = RideHistoryRecord(
            id = UUID.randomUUID().toString(),
            provider = RideLogProvider.DIDI,
            status = RideLogStatus.SKIPPED,
            recordedAtEpochMillis = 300L,
            estimatedFareEgp = 100.0,
            estimatedNetEgp = 60.0,
        )
        DriverOperationsRules.validateRecord(record)
        assertNull(record.actualNetEgpOrNull())
    }

    @Test
    fun appendKeepsUniqueRecordsAndEnforcesTheHistoryLimit() {
        val record = completedRide()
        val first = DriverOperationsRules.append(DriverOperationsState(), record)
        val sameIdUpdated = DriverOperationsRules.append(
            first,
            record.copy(estimatedFareEgp = 230.0),
        )
        assertEquals(1, sameIdUpdated.rideHistory.size)
        assertEquals(230.0, sameIdUpdated.rideHistory.single().estimatedFareEgp!!, 0.0001)

        val filled = (0 until DriverOperationsRules.MAX_RIDE_RECORDS).fold(
            DriverOperationsState(),
        ) { state, index ->
            DriverOperationsRules.append(
                state,
                RideHistoryRecord(
                    id = UUID.randomUUID().toString(),
                    provider = RideLogProvider.OTHER,
                    status = RideLogStatus.SKIPPED,
                    recordedAtEpochMillis = index.toLong(),
                ),
            )
        }
        val rejected = runCatching {
            DriverOperationsRules.append(filled, completedRide(recordedAtEpochMillis = 10_000L))
        }.exceptionOrNull()
        assertTrue(rejected is IllegalStateException)
        assertEquals(DriverOperationsRules.MAX_RIDE_RECORDS, filled.rideHistory.size)
        assertTrue(filled.rideHistory.any { it.recordedAtEpochMillis == 0L })
        assertFalse(filled.rideHistory.any { it.recordedAtEpochMillis == 10_000L })
    }

    @Test
    fun sourceOfferLinkMustBeNonBlankAndBounded() {
        val valid = completedRide().copy(sourceOfferId = "offer-123")
        DriverOperationsRules.validateRecord(valid)
        assertEquals("offer-123", valid.sourceOfferId)

        val blank = runCatching {
            DriverOperationsRules.validateRecord(completedRide().copy(sourceOfferId = "  "))
        }.exceptionOrNull()
        val tooLong = runCatching {
            DriverOperationsRules.validateRecord(completedRide().copy(sourceOfferId = "x".repeat(129)))
        }.exceptionOrNull()

        assertTrue(blank is IllegalArgumentException)
        assertTrue(tooLong is IllegalArgumentException)
    }

    @Test
    fun appendPreservesOriginatingOfferLink() {
        val linked = completedRide().copy(sourceOfferId = "offer-abc")
        val saved = DriverOperationsRules.append(DriverOperationsState(), linked)
        assertEquals("offer-abc", saved.rideHistory.single().sourceOfferId)
    }

    @Test
    fun nonCompletedStatusesNeverCarryActualTripFinancialsAndExpiredIsCounted() {
        val statuses = listOf(
            RideLogStatus.ACCEPTED,
            RideLogStatus.SKIPPED,
            RideLogStatus.CANCELLED,
            RideLogStatus.EXPIRED,
        )
        val records = statuses.mapIndexed { index, status ->
            RideHistoryRecord(
                id = UUID.randomUUID().toString(),
                provider = RideLogProvider.DIDI,
                status = status,
                recordedAtEpochMillis = 400L + index,
                estimatedFareEgp = 100.0,
                estimatedNetEgp = 60.0,
            )
        }
        records.forEach(DriverOperationsRules::validateRecord)
        val invalidExpired = runCatching {
            DriverOperationsRules.validateRecord(
                records.last().copy(actualDriverPayoutEgp = 90.0),
            )
        }.exceptionOrNull()
        assertTrue(invalidExpired is IllegalArgumentException)

        val summary = RideHistoryAnalytics.summarize(records)
        assertEquals(1, summary.acceptedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(1, summary.cancelledCount)
        assertEquals(1, summary.expiredCount)
    }

    @Test
    fun summaryIncludesOnlyCompletedActualRideOutcomes() {
        val records = listOf(
            completedRide(),
            RideHistoryRecord(
                id = UUID.randomUUID().toString(),
                provider = RideLogProvider.DIDI,
                status = RideLogStatus.SKIPPED,
                recordedAtEpochMillis = 300L,
                estimatedNetEgp = -5.0,
            ),
        )
        val summary = RideHistoryAnalytics.summarize(records)
        assertEquals(1, summary.completedCount)
        assertEquals(1, summary.skippedCount)
        assertEquals(130.0, summary.actualNetTotalEgp!!, 0.0001)
        assertEquals(14.0, summary.actualDistanceTotalKm, 0.0001)
        assertEquals(45.0, summary.actualTimeTotalMinutes, 0.0001)
        assertEquals(173.333333, summary.averageActualNetPerHourEgp!!, 0.0001)
        assertEquals(1, summary.comparedEstimateCount)
        assertEquals(10.0, summary.averageActualMinusEstimatedNetEgp!!, 0.0001)
    }

    private fun completedRide(recordedAtEpochMillis: Long) =
        completedRide().copy(recordedAtEpochMillis = recordedAtEpochMillis)
}
