package com.mosaabai.fleetcommander.operations

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

@RunWith(AndroidJUnit4::class)
class DriverOperationsStoreDeviceTest {
    @Test
    fun encryptedV9TimedRentalLedgerRoundTripsThroughAndroidKeystoreAndAtomicFile() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "d" + UUID.randomUUID().toString().replace("-", "").take(12)
        val store = DriverOperationsStore(context, isolatedId)
        try {
            store.saveVehicleProfile(
                VehicleOperatingProfile(
                    updatedAtEpochMillis = 1_000L,
                    blendedFuelCostEgpPerKm = 1.50,
                    rentalPerShiftEgp = 500.0,
                    rentalFullDayEgp = 800.0,
                    rentalMode = VehicleRentalMode.PER_SHIFT,
                    shiftCoverageMinutes = 60.0,
                    fullDayCoverageMinutes = 1_440.0,
                )
            )

            val started = store.startRentalPeriod(2_000L)
            store.appendRentalActivity(
                started.id,
                RentalPeriodActivity(
                    id = UUID.randomUUID().toString(),
                    type = RentalActivityType.PICKUP_APPROACH,
                    durationMinutes = 15.0,
                    recordedAtEpochMillis = 902_000L,
                    startedAtEpochMillis = 2_000L,
                    endedAtEpochMillis = 902_000L,
                ),
            )
            store.appendRentalActivity(
                started.id,
                RentalPeriodActivity(
                    id = UUID.randomUUID().toString(),
                    type = RentalActivityType.PASSENGER_RIDE,
                    durationMinutes = 30.0,
                    recordedAtEpochMillis = 2_702_000L,
                    startedAtEpochMillis = 902_000L,
                    endedAtEpochMillis = 2_702_000L,
                ),
            )
            store.appendRentalActivity(
                started.id,
                RentalPeriodActivity(
                    id = UUID.randomUUID().toString(),
                    type = RentalActivityType.SEARCH_WAIT,
                    durationMinutes = 15.0,
                    recordedAtEpochMillis = 3_602_000L,
                    startedAtEpochMillis = 2_702_000L,
                    endedAtEpochMillis = 3_602_000L,
                ),
            )
            store.closeRentalPeriod(started.id, 3_603_000L)

            val reloaded = DriverOperationsStore(context, isolatedId).load()
            val period = reloaded.rentalPeriods.single()
            assertEquals(1.50, reloaded.vehicleProfile!!.blendedFuelCostEgpPerKm!!, 0.0001)
            assertEquals(RentalPeriodStatus.CLOSED, period.status)
            assertEquals(60.0, period.recordedMinutes, 0.0001)
            assertEquals(500.0, period.allocatedCostEgp!!, 0.0001)
            assertEquals(3, period.activities.size)
            assertEquals(2_000L, period.activities.first().startedAtEpochMillis)
            assertEquals(3_602_000L, period.activities.last().endedAtEpochMillis)
        } finally {
            store.clear()
        }
    }
    @Test
    fun concurrentStoreInstancesDoNotLoseReadModifyWriteUpdates() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val isolatedId = "r" + UUID.randomUUID().toString().replace("-", "").take(12)
        val first = DriverOperationsStore(context, isolatedId)
        val second = DriverOperationsStore(context, isolatedId)
        val workers = 24
        val start = CountDownLatch(1)
        val finished = CountDownLatch(workers)
        val failure = AtomicReference<Throwable?>(null)
        val executor = Executors.newFixedThreadPool(8)

        try {
            repeat(workers) { index ->
                executor.execute {
                    try {
                        start.await()
                        val record = RideHistoryRecord(
                            id = UUID.nameUUIDFromBytes("concurrent-ride-$index".toByteArray()).toString(),
                            provider = RideLogProvider.UBER,
                            status = RideLogStatus.SKIPPED,
                            recordedAtEpochMillis = 10_000L + index,
                        )
                        (if (index % 2 == 0) first else second).appendRide(record)
                    } catch (error: Throwable) {
                        failure.compareAndSet(null, error)
                    } finally {
                        finished.countDown()
                    }
                }
            }

            start.countDown()
            assertTrue("Concurrent writes did not finish", finished.await(30, TimeUnit.SECONDS))
            failure.get()?.let { throw AssertionError("Concurrent store write failed", it) }
            assertEquals(workers, first.load().rideHistory.size)
        } finally {
            executor.shutdownNow()
            first.clear()
        }
    }

}
