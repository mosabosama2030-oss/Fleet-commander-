package com.mosaabai.fleetcommander.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mosaabai.fleetcommander.ai.LlmProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class ProviderCredentialsVaultDeviceTest {
    @Test
    fun concurrentVaultInstancesPreserveBothProviderKeysAndDefaultDenyAttestation() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "v" + UUID.randomUUID().toString().replace("-", "").take(20)
        val first = ProviderCredentialsVault(context, isolatedId)
        val second = ProviderCredentialsVault(context, isolatedId)
        val start = CountDownLatch(1)
        val finished = CountDownLatch(2)
        val failure = AtomicReference<Throwable?>(null)
        val executor = Executors.newFixedThreadPool(2)

        try {
            executor.execute {
                try {
                    start.await()
                    first.saveApiKey(LlmProvider.GROQ, "gsk_test_isolated")
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    finished.countDown()
                }
            }
            executor.execute {
                try {
                    start.await()
                    second.saveApiKey(LlmProvider.GEMINI, "gemini_test_isolated")
                } catch (error: Throwable) {
                    failure.compareAndSet(null, error)
                } finally {
                    finished.countDown()
                }
            }

            start.countDown()
            assertTrue("Concurrent vault writes did not finish", finished.await(30, TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("Concurrent provider-vault write failed", it) }

            val reloaded = ProviderCredentialsVault(context, isolatedId).load()
            assertEquals("gsk_test_isolated", reloaded.groqApiKey)
            assertEquals("gemini_test_isolated", reloaded.geminiApiKey)
            assertFalse(reloaded.groqFreeTierOnlyAttested)
            assertFalse(reloaded.geminiFreeTierOnlyAttested)
            assertTrue(reloaded.hasAnyKey())
        } finally {
            executor.shutdownNow()
            first.clear()
        }
    }
}
