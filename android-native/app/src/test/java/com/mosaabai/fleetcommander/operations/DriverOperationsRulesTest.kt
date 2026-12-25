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
    fun acceptsDualFuelProfileWithAlternativeShiftAndFullDayRentals() {
        val candidate = profile().copy(
            blendedFuelCostEgpPerKm = 1.50,
            rentalPerShiftEgp = 500.0,
            rentalFullDayEgp = 800.0,
            rentalMode = VehicleRentalMode.PER_SHIFT,
            shiftCoverageMinutes = 600.0,
            fullDayCoverageMinutes = 1_440.0,
        )
        DriverOperationsRules.validateProfile(candidate)
        assertEquals(1.50, candidate.blendedFuelCostEgpPerKm!!, 0.0001)
        assertEquals(500.0, candidate.selectedRentalAmountEgp()!!, 0.0001)
        assertEquals(600.0, candidate.selectedRentalCoverageMinutes()!!, 0.0001)

        val fullDay = candidate.copy(rentalMode = VehicleRentalMode.FULL_DAY)
        DriverOperationsRules.validateProfile(fullDay)
        assertEquals(800.0, fullDay.selectedRentalAmountEgp()!!, 0.0001)
        assertEquals(1_440.0, fullDay.selectedRentalCoverageMinutes()!!, 0.0001)
    }

    @Test
    fun rejectsSelectedRentalModeWithoutItsMatchingAmountOrCoverage() {
        val missingAmount = runCatching {
            DriverOperationsRules.validateProfile(
                profile().copy(
                    rentalMode = VehicleRentalMode.FULL_DAY,
                    rentalFullDayEgp = null,
                )
            )
        }.exceptionOrNull()
        val invalidCoverage = runCatching {
            DriverOperationsRules.validateProfile(
                profile().copy(
                    rentalMode = VehicleRentalMode.PER_SHIFT,
                    rentalPerShiftEgp = 500.0,
                    shiftCoverageMinutes = 0.0,
                )
            )
        }.exceptionOrNull()
        assertTrue(missingAmount is IllegalArgumentException)
        assertTrue(invalidCoverage is IllegalArgumentException)
    }

    @Test
    fun confirmedNoRentProfileIsValidButAnUnsetRentalModeRemainsUnconfigured() {
        val noRent = VehicleOperatingProfile(
            updatedAtEpochMillis = 1L,
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = VehicleRentalMode.NO_RENT,
        )
        DriverOperationsRules.validateProfile(noRent)

        val missingMode = noRent.copy(rentalMode = null)
        DriverOperationsRules.validateProfile(missingMode)
        assertEquals(
            VehicleRentalAllocationStatus.NEEDS_DATA,
            VehicleRentalAllocationEngine.rate(missingMode).status,
        )
    }

    @Test
    fun noRentProfileCannotStartOrPersistAPaidRentalLedger() {
        val noRent = VehicleOperatingProfile(
            updatedAtEpochMillis = 1L,
            blendedFuelCostEgpPerKm = 1.50,
            maintenanceCostEgpPerKm = 0.8,
            rentalMode = VehicleRentalMode.NO_RENT,
        )
        val start = runCatching {
            DriverOperationsRules.startRentalPeriod(
                state = DriverOperationsState(),
                profile = noRent,
                startedAtEpochMillis = 2L,
            )
        }.exceptionOrNull()
        assertTrue(start is IllegalArgumentException)

        val invalidPeriod = RentalPeriodLedger(
            id = "11111111-1111-4111-8111-111111111111",
            mode = VehicleRentalMode.NO_RENT,
            amountEgp = 0.0,
            coverageMinutes = 60.0,
            startedAtEpochMillis = 2L,
        )
        val validation = runCatching {
            DriverOperationsRules.validateRentalPeriod(invalidPeriod)
        }.exceptionOrNull()
        assertTrue(validation is IllegalArgumentException)
    }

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
