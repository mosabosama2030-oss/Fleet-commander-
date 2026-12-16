package com.mosaabai.fleetcommander.notifications

/**
 * Process-wide mutual exclusion for the one encrypted ride-offer inbox file.
 *
 * Store objects each own an AtomicFile wrapper, so instance-level @Synchronized is
 * insufficient when multiple callers construct separate RideOfferInboxStore objects.
 * All file reads and read/modify/write operations must enter this shared lock.
 */
internal object RideOfferInboxFileLock {
    private val monitor = Any()

    fun <T> withLock(block: () -> T): T =
        synchronized(monitor) { block() }
}
