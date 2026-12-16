package com.mosaabai.fleetcommander.notifications

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferEventBusTest {
    private fun event(id: String, at: Long) = RideOfferEvent(
        id = id,
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = at,
        fareAmount = 100.0,
        currency = "EGP",
        distanceKm = 8.0,
        distanceMeaning = RideDistanceMeaning.TRIP,
        pickup = null,
        destination = null,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    )

    @Test
    fun slowCollectorDoesNotRejectTheNewestOffer() = runBlocking {
        val firstDeliveryStarted = CompletableDeferred<Unit>()
        val releaseCollector = CompletableDeferred<Unit>()
        val newestObserved = CompletableDeferred<String>()

        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            RideOfferEventBus.events.collect { offer ->
                if (firstDeliveryStarted.complete(Unit)) {
                    releaseCollector.await()
                }
                if (offer.id == "offer-100") {
                    newestObserved.complete(offer.id)
                }
            }
        }

        try {
            assertTrue(RideOfferEventBus.publish(event("seed", 1L)))
            withTimeout(TimeUnit.SECONDS.toMillis(2)) { firstDeliveryStarted.await() }

            (1..100).forEach { index ->
                assertTrue(RideOfferEventBus.publish(event("offer-$index", index.toLong() + 1L)))
            }

            assertEquals("offer-100", RideOfferEventBus.events.replayCache.last().id)
            releaseCollector.complete(Unit)
            assertEquals(
                "offer-100",
                withTimeout(TimeUnit.SECONDS.toMillis(2)) { newestObserved.await() },
            )
        } finally {
            releaseCollector.complete(Unit)
            collector.cancelAndJoin()
        }
    }
}
