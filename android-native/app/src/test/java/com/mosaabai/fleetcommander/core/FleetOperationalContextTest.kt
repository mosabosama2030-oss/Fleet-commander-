package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FleetOperationalContextTest {
    private val now = 20_000_000L

    @Test
    fun includesOnlyFreshOfferFactsAndNeverCopiesRouteAddresses() {
        val context = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = null,
            latestOffer = offer(receivedAt = now - 15_000L),
            vehicleProfile = null,
        )

        assertTrue(context.contains("Uber Driver"))
        assertTrue(context.contains("125.00 EGP"))
        assertTrue(context.contains("مسافة الوصول للاستلام 2.5 كم"))
        assertFalse(context.contains("Nasr City"))
        assertFalse(context.contains("New Cairo"))
    }

    @Test
    fun staleAndFutureOffersAreExcluded() {
        val stale = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = null,
            latestOffer = offer(receivedAt = now - FleetOperationalContext.MAX_LIVE_OFFER_AGE_MILLIS - 1),
            vehicleProfile = null,
        )
        val future = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = null,
            latestOffer = offer(receivedAt = now + 1),
            vehicleProfile = null,
        )

        assertTrue(stale.isEmpty())
        assertTrue(future.isEmpty())
    }

    @Test
    fun missingVehicleValuesAreNotRenderedAsZero() {
        val context = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = null,
            latestOffer = null,
            vehicleProfile = VehicleOperatingProfile(updatedAtEpochMillis = now),
        )

        assertTrue(context.contains("الإيجار: وضع الإيجار أو مدة التغطية يحتاج إلى استكمال"))
        assertFalse(context.contains("0"))
        assertFalse(context.contains("0.00 جنيه"))
    }

    @Test
    fun includesActiveShiftElapsedTimeAndPauseState() {
        val started = ShiftSessionPolicy.start(emptyList(), now - 120 * 60_000L).single()
        val paused = ShiftSessionPolicy.pause(
            sessions = listOf(started),
            shiftId = started.id,
            nowEpochMillis = now - 30 * 60_000L,
        ).single()

        val context = FleetOperationalContext.build(
            nowEpochMillis = now,
            activeShift = paused,
            latestOffer = null,
            vehicleProfile = null,
        )

        assertTrue(context.contains("متوقف مؤقتًا"))
        assertTrue(context.contains("90 دقيقة"))
    }

    @Test
    fun attachLeavesPromptUnchangedWhenNoContextExists() {
        assertTrue(FleetOperationalContext.attach("  سؤالي  ", "").contentEquals("سؤالي"))
    }

    private fun offer(receivedAt: Long) = RideOfferEvent(
        id = "screen-offer",
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = receivedAt,
        fareAmount = 125.0,
        currency = "EGP",
        distanceKm = 2.5,
        distanceMeaning = RideDistanceMeaning.TO_PICKUP,
        pickup = "Nasr City",
        destination = "New Cairo",
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )
}
