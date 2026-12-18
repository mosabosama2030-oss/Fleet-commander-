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

        withContext(Dispatchers.IO) {
            inboxStore.append(event)
        }
        RideOfferEventBus.publish(event)
    }
}
