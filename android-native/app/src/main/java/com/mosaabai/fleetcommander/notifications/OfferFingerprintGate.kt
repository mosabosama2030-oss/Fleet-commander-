package com.mosaabai.fleetcommander.notifications

import java.util.concurrent.atomic.AtomicReference

/**
 * Suppresses repeated screen snapshots while an offer is being ingested.
 *
 * If ingestion fails, only the fingerprint associated with that failed attempt may be
 * released. A delayed failure must never clear a newer offer's fingerprint.
 */
internal class OfferFingerprintGate {
    private val lastFingerprint = AtomicReference<String?>(null)

    fun markIfChanged(fingerprint: String): Boolean {
        while (true) {
            val previous = lastFingerprint.get()
            if (previous == fingerprint) return false
            if (lastFingerprint.compareAndSet(previous, fingerprint)) return true
        }
    }

    /** Release this offer for retry after an ingestion exception. */
    fun retryAfterFailure(fingerprint: String): Boolean =
        lastFingerprint.compareAndSet(fingerprint, null)

    fun reset() {
        lastFingerprint.set(null)
    }
}
