package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.operations.RideHistoryFacts
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetOperationalContextRideHistoryTest {
    private val now = 20L * RideHistoryFacts.DAY_MILLIS
    private val history = listOf(
        RideHistoryRecord(
            id = "SECRET-RIDE-ID",
            provider = RideLogProvider.UBER,
            status = RideLogStatus.COMPLETED,
            recordedAtEpochMillis = now - 60_000L,
            actualDriverPayoutEgp = 200.0,
            actualFuelCostEgp = 30.0,
            actualMaintenanceCostEgp = 20.0,
            actualOtherCostsEgp = 10.0,
            actualDurationMinutes = 60.0,
            actualTotalDistanceKm = 25.0,
            sourceOfferId = "SECRET-OFFER",
            zoneId = "SECRET-ZONE",
        ),
    )

    private fun build(include: Boolean, rides: List<RideHistoryRecord> = history) = FleetOperationalContext.build(
        nowEpochMillis = now,
        activeShift = null,
        latestOffer = null,
        vehicleProfile = null,
        rideHistory = rides,
        includeRideHistory = include,
    )

    @Test
    fun theHistoryIsNotAttachedUnlessTheQuestionAsksForIt() {
        assertTrue(build(include = false).isEmpty())
    }

    @Test
    fun whenAskedForTheContextHasAggregatesAndTheExactNet() {
        val context = build(include = true)

        assertTrue(context, context.contains("1 رحلة مكتملة"))
        assertTrue(context, context.contains("صافي فعلي 140.00 جنيه"))
        assertTrue(context, context.contains("140.00 جنيه/ساعة"))
        assertTrue(context, context.contains("مسافة مسجلة 25.0 كم"))
        assertTrue(context.contains("نافذة متحركة وليست يومًا تقويميًا"))
    }

    @Test
    fun noIdentifierZoneOrOfferIdEverLeaves() {
        assertFalse(build(include = true).contains("SECRET"))
    }

    @Test
    fun anEmptyOrNonCompletedHistoryAddsNothing() {
        assertTrue(build(include = true, rides = emptyList()).isEmpty())
        assertTrue(build(include = true, rides = history.map { it.copy(status = RideLogStatus.SKIPPED) }).isEmpty())
    }

    @Test
    fun theExistingCallersKeepTheirBehaviour() {
        val legacy = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = null,
            latestOffer = null,
            vehicleProfile = null,
        )
        assertEquals("", legacy)
    }

    @Test
    fun theGuardAcceptsEveryFigureTheContextItselfProduced() {
        val context = build(include = true)
        val echoed = "صافيك 140.00 جنيه، ومتوسطك 140 جنيه في الساعة على 25.0 كم."

        assertTrue(AssistantNumberGuard.unverifiedFigures(echoed, context, "").isEmpty())
    }
}
