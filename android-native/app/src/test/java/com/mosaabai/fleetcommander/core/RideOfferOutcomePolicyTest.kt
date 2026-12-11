package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideOfferOutcome
import com.mosaabai.fleetcommander.notifications.RideOfferOutcomeStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferOutcomePolicyTest {
    private fun completedOutcome() = RideOfferOutcome(
        offerId = "offer-123",
        provider = RideProvider.UBER,
        offerReceivedAtEpochMillis = 1_000L,
        status = RideOfferOutcomeStatus.COMPLETED,
        recordedAtEpochMillis = 4_000L,
        actualDriverPayoutEgp = 250.0,
        actualTotalDistanceKm = 20.0,
        actualDurationMinutes = 50.0,
        actualOtherCostsEgp = 10.0,
        fuelPriceEgpPerLiterSnapshot = 12.0,
        fuelEfficiencyKmPerLiterSnapshot = 10.0,
        vehicleReserveEgpPerKmSnapshot = 1.5,
        estimatedNetEgp = 170.0,
        estimatedNetPerHourEgp = 204.0,
    )

    @Test
    fun calculatesActualNetAndEstimateVarianceFromDriverPayout() {
        val result = RideOfferOutcomePolicy.calculate(completedOutcome())

        assertTrue(result.isCalculated)
        assertEquals(24.0, result.actualFuelCostEgp!!, 0.001)
        assertEquals(30.0, result.actualVehicleReserveEgp!!, 0.001)
        assertEquals(186.0, result.actualOperatingNetEgp!!, 0.001)
        assertEquals(223.2, result.actualNetPerHourEgp!!, 0.001)
        assertEquals(16.0, result.netVarianceEgp!!, 0.001)
        assertEquals(19.2, result.hourlyVarianceEgp!!, 0.001)
    }

    @Test
    fun doesNotDeductPlatformCommissionFromDriverPayoutAgain() {
        val result = RideOfferOutcomePolicy.calculate(completedOutcome())

        // 250 EGP is explicitly the driver's post-platform payout:
        // 250 - (20 / 10 * 12) - (20 * 1.5) - 10 = 186.
        assertEquals(186.0, result.actualOperatingNetEgp!!, 0.001)
    }

    @Test
    fun returnsMissingCostAssumptionsInsteadOfInventingThem() {
        val result = RideOfferOutcomePolicy.calculate(
            completedOutcome().copy(
                fuelPriceEgpPerLiterSnapshot = null,
                fuelEfficiencyKmPerLiterSnapshot = null,
                vehicleReserveEgpPerKmSnapshot = null,
            ),
        )

        assertFalse(result.isCalculated)
        assertNull(result.actualOperatingNetEgp)
        assertTrue(result.missingInputs.any { it.contains("الوقود") })
        assertTrue(result.missingInputs.any { it.contains("كفاءة") })
        assertTrue(result.missingInputs.any { it.contains("الصيانة") })
    }

    @Test
    fun historicalOutcomeUsesCostAssumptionsSavedWithThatRecord() {
        val oldCostSnapshot = completedOutcome()
        val newerCostSnapshot = completedOutcome().copy(
            fuelPriceEgpPerLiterSnapshot = 20.0,
            fuelEfficiencyKmPerLiterSnapshot = 5.0,
            vehicleReserveEgpPerKmSnapshot = 3.0,
        )

        val oldResult = RideOfferOutcomePolicy.calculate(oldCostSnapshot)
        val newResult = RideOfferOutcomePolicy.calculate(newerCostSnapshot)

        assertEquals(186.0, oldResult.actualOperatingNetEgp!!, 0.001)
        assertEquals(110.0, newResult.actualOperatingNetEgp!!, 0.001)
    }

    @Test
    fun skippedOrCancelledOffersDoNotHaveAnActualProfitCalculation() {
        val skipped = completedOutcome().copy(
            status = RideOfferOutcomeStatus.SKIPPED,
            actualDriverPayoutEgp = null,
            actualTotalDistanceKm = null,
            actualDurationMinutes = null,
            actualOtherCostsEgp = null,
            fuelPriceEgpPerLiterSnapshot = null,
            fuelEfficiencyKmPerLiterSnapshot = null,
            vehicleReserveEgpPerKmSnapshot = null,
        )

        val result = RideOfferOutcomePolicy.calculate(skipped)
        assertFalse(result.isCalculated)
        assertNull(result.actualOperatingNetEgp)
        assertTrue(result.missingInputs.isEmpty())
    }

    @Test
    fun validatesRequiredActualFieldsForCompletedOutcomes() {
        val incomplete = completedOutcome().copy(actualDurationMinutes = null)
        val failure = runCatching { RideOfferOutcomePolicy.validate(incomplete) }

        assertTrue(failure.isFailure)
    }

    @Test
    fun rejectsFinancialFieldsForSkippedOffers() {
        val invalid = completedOutcome().copy(
            status = RideOfferOutcomeStatus.SKIPPED,
        )
        val failure = runCatching { RideOfferOutcomePolicy.validate(invalid) }

        assertTrue(failure.isFailure)
    }

    @Test
    fun rejectsInvalidTimeAndNonFiniteFinancialValues() {
        val invalidPayout = completedOutcome().copy(actualDriverPayoutEgp = Double.NaN)
        val invalidTime = completedOutcome().copy(recordedAtEpochMillis = 999L)
        val invalidCostSnapshot = completedOutcome().copy(fuelPriceEgpPerLiterSnapshot = Double.NaN)

        assertTrue(runCatching { RideOfferOutcomePolicy.validate(invalidPayout) }.isFailure)
        assertTrue(runCatching { RideOfferOutcomePolicy.validate(invalidTime) }.isFailure)
        assertTrue(runCatching { RideOfferOutcomePolicy.validate(invalidCostSnapshot) }.isFailure)
    }
}
