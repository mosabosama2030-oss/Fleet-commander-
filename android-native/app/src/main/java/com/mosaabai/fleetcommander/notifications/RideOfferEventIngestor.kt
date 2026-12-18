package com.mosaabai.fleetcommander.notifications

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Single persistence-before-publish path for approved on-device offer sources. */
internal class RideOfferEventIngestor(context: Context) {
    private val inboxStore = RideOfferInboxStore(context.applicationContext)
    private val mutex = Mutex()
    private var publisherInitialized = false

    suspend fun appendAndPublish(event: RideOfferEvent): Boolean = mutex.withLock {
        val existingEvents = withContext(Dispatchers.IO) { inboxStore.load() }
        if (!publisherInitialized) {
            RideOfferEventBus.initializeLatestTimestamp(
                existingEvents.maxOfOrNull { it.receivedAtEpochMillis },
            )
            publisherInitialized = true
        }

        if (RideOfferDuplicatePolicy.isDuplicate(event, existingEvents)) {
            return@withLock false
        }

        withContext(Dispatchers.IO) {
            inboxStore.append(event)
        }
        RideOfferEventBus.publish(event)
    }
}
