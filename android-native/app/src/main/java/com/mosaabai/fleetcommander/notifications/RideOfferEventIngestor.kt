package com.mosaabai.fleetcommander.notifications

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Single persistence-before-publish path for approved on-device offer sources.
 * Only parsed fields enter the encrypted inbox; source screen/notification text is discarded.
 */
internal class RideOfferEventIngestor(context: Context) {
    private val inboxStore = RideOfferInboxStore(context.applicationContext)
    private val mutex = Mutex()
    private var publisherInitialized = false

    suspend fun appendAndPublish(event: RideOfferEvent): Boolean = mutex.withLock {
        if (!publisherInitialized) {
            val watermark = withContext(Dispatchers.IO) {
                inboxStore.load().maxOfOrNull { it.receivedAtEpochMillis }
            }
            RideOfferEventBus.initializeLatestTimestamp(watermark)
            publisherInitialized = true
        }

        OfferVerdictLatency.mark(event.id, OfferVerdictStage.QUEUED)
        withContext(Dispatchers.IO) {
            inboxStore.append(event)
        }
        // The durable write is the only disk work on the live path; its cost is
        // measured separately from the verdict arithmetic.
        OfferVerdictLatency.mark(event.id, OfferVerdictStage.PERSISTED)
        RideOfferEventBus.publish(event)
    }
}
