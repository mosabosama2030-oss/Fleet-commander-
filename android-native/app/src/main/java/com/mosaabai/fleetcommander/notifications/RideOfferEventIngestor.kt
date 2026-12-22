package com.mosaabai.fleetcommander.notifications

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Single persistence-before-publish path for approved on-device offer sources. */
internal class RideOfferEventIngestor(context: Context) {
    private val appContext = context.applicationContext
    private val inboxStore = RideOfferInboxStore(appContext)
    private var publisherInitialized = false

    suspend fun appendAndPublish(
        event: RideOfferEvent,
        requireScreenConsent: Boolean = false,
        requiredScreenConsentGeneration: String? = null,
    ): Boolean = ingestionMutex.withLock {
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

        if (requireScreenConsent) {
            val generation = requiredScreenConsentGeneration ?: return@withLock false
            withContext(Dispatchers.IO) {
                // The exact grant generation is checked under the same lock as encrypted
                // append + publication. A revoke/regrant invalidates pre-revoke snapshots.
                AccessibilityScreenConsent.withCurrentConsentForGeneration(
                    appContext,
                    generation,
                ) {
                    inboxStore.append(event)
                    RideOfferEventBus.publish(event)
                } ?: false
            }
        } else {
            // Preserve the original notification-source publication context.
            withContext(Dispatchers.IO) { inboxStore.append(event) }
            RideOfferEventBus.publish(event)
        }
    }

    private companion object {
        // Both Android services own an ingestor instance; serialize them process-wide.
        val ingestionMutex = Mutex()
    }
}
