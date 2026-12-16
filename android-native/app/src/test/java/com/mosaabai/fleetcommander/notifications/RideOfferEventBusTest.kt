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
            RideOfferEventBus.initializeLatestTimestamp(null)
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
    @Test
    fun persistedInboxWatermarkRejectsOlderFirstEventAfterProcessStart() {
        val emitted = mutableListOf<RideOfferEvent>()
        val publisher = MonotonicRideOfferPublisher(
            emit = { event ->
                emitted += event
                true
            },
            initiallyInitialized = false,
        )

        // Fail closed until the service loads the encrypted inbox watermark.
        assertTrue(!publisher.publish(event("before-hydration", 900L)))
        assertTrue(emitted.isEmpty())

        publisher.initialize(1_000L)
        assertTrue(!publisher.publish(event("persisted-old", 999L)))
        assertTrue(!publisher.publish(event("same-time", 1_000L)))
        assertTrue(publisher.publish(event("new-after-start", 1_001L)))

        assertEquals(listOf("new-after-start"), emitted.map { it.id })
    }

    @Test
    fun repeatedWatermarkInitializationNeverMovesThePublicationFloorBackward() {
        val emitted = mutableListOf<RideOfferEvent>()
        val publisher = MonotonicRideOfferPublisher(
            emit = { event ->
                emitted += event
                true
            },
            initiallyInitialized = false,
        )

        publisher.initialize(2_000L)
        publisher.initialize(1_500L)
        assertTrue(!publisher.publish(event("stale-after-rebind", 1_999L)))
        assertTrue(publisher.publish(event("fresh-after-rebind", 2_001L)))

        assertEquals(listOf("fresh-after-rebind"), emitted.map { it.id })
    }

    @Test
    fun olderAndSameMillisecondOffersCannotReplaceTheLiveOffer() {
        val emitted = mutableListOf<RideOfferEvent>()
        val publisher = MonotonicRideOfferPublisher(emit = { event ->
            emitted += event
            true
        })

        assertTrue(publisher.publish(event("newest", 2_000L)))
        assertTrue(!publisher.publish(event("older", 1_999L)))
        assertTrue(!publisher.publish(event("ambiguous-same-time", 2_000L)))

        assertEquals(listOf("newest"), emitted.map { it.id })
    }

    @Test
    fun concurrentPublishersNeverEmitAnOlderTimestampAfterANewerOne() = runBlocking {
        val emitted = java.util.Collections.synchronizedList(mutableListOf<Long>())
        val publisher = MonotonicRideOfferPublisher(emit = { offer ->
            emitted += offer.receivedAtEpochMillis
            true
        })
        val workers = 8
        val eventsPerWorker = 250
        val executor = java.util.concurrent.Executors.newFixedThreadPool(workers)
        val start = java.util.concurrent.CountDownLatch(1)

        try {
            val jobs = (0 until workers).map { worker ->
                executor.submit {
                    assertTrue(start.await(2, TimeUnit.SECONDS))
                    repeat(eventsPerWorker) { index ->
                        val timestamp = (worker * eventsPerWorker + index + 1).toLong()
                        publisher.publish(event("offer-$timestamp", timestamp))
                    }
                }
            }

            start.countDown()
            jobs.forEach { it.get(10, TimeUnit.SECONDS) }

            val ordered = synchronized(emitted) { emitted.toList() }
            assertTrue(ordered.isNotEmpty())
            assertTrue(ordered.zipWithNext().all { (older, newer) -> older < newer })
            assertEquals((workers * eventsPerWorker).toLong(), ordered.last())
        } finally {
            executor.shutdownNow()
        }
    }

}
