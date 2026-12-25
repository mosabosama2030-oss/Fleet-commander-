package com.mosaabai.fleetcommander.data

import java.io.File

/**
 * Serializes read/modify/write transactions for the same AtomicFile inside this app process.
 *
 * @Synchronized on a store instance is insufficient when a foreground service and UI
 * construct separate store objects for the same backing file. Lock identity is therefore
 * derived from the normalized absolute path, not the wrapper instance.
 */
internal object AtomicFileLockRegistry {
    private val locks = HashMap<String, Any>()

    fun <T> withLock(file: File, operation: () -> T): T {
        val key = file.absoluteFile.normalize().path
        val lock = synchronized(locks) {
            locks.getOrPut(key) { Any() }
        }
        return synchronized(lock) { operation() }
    }
}
