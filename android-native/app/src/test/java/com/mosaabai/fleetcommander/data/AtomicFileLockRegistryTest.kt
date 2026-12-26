package com.mosaabai.fleetcommander.data

import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AtomicFileLockRegistryTest {
    @Test
    fun separateStoreInstancesForSamePathSerializeReadModifyWriteTransactions() {
        val file = File("build/test-locks/shared-state.enc").absoluteFile
        val workers = 8
        val iterations = 500
        val ready = CountDownLatch(workers)
        val start = CountDownLatch(1)
        val counter = AtomicInteger(0)
        val executor = Executors.newFixedThreadPool(workers)

        try {
            val futures = (0 until workers).map {
                executor.submit {
                    // A fresh File wrapper models independently constructed store instances.
                    val sameBackingFile = File(file.path)
                    ready.countDown()
                    check(start.await(5, TimeUnit.SECONDS))
                    repeat(iterations) {
                        AtomicFileLockRegistry.withLock(sameBackingFile) {
                            val current = counter.get()
                            Thread.yield()
                            counter.set(current + 1)
                        }
                    }
                }
            }

            assertTrue("workers did not become ready", ready.await(5, TimeUnit.SECONDS))
            start.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
            assertEquals(workers * iterations, counter.get())
        } finally {
            start.countDown()
            executor.shutdownNow()
            assertTrue("executor did not terminate", executor.awaitTermination(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun lockIsReleasedWhenTransactionThrows() {
        val file = File("build/test-locks/exception.enc").absoluteFile

        val failure = runCatching {
            AtomicFileLockRegistry.withLock(file) {
                throw IllegalStateException("expected test failure")
            }
        }.exceptionOrNull()

        assertTrue(failure is IllegalStateException)
        assertFalse(
            "a failed transaction must not poison the path lock",
            runCatching {
                AtomicFileLockRegistry.withLock(File(file.path)) { true }
            }.isFailure,
        )
    }
}
