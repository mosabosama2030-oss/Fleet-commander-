package com.mosaabai.fleetcommander.notifications

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferInboxFileLockTest {
    @Test
    fun sharedLockSerializesIndependentStoreCallers() {
        val workerCount = 8
        val incrementsPerWorker = 250
        val executor = Executors.newFixedThreadPool(workerCount)
        val start = CountDownLatch(1)
        val value = AtomicInteger(0)

        try {
            val jobs = (1..workerCount).map {
                executor.submit {
                    assertTrue(start.await(2, TimeUnit.SECONDS))
                    repeat(incrementsPerWorker) {
                        RideOfferInboxFileLock.withLock {
                            val previous = value.get()
                            Thread.yield()
                            value.set(previous + 1)
                        }
                    }
                }
            }

            start.countDown()
            jobs.forEach { it.get(5, TimeUnit.SECONDS) }

            assertEquals(workerCount * incrementsPerWorker, value.get())
        } finally {
            executor.shutdownNow()
        }
    }
}
