package com.mosaabai.fleetcommander.operations

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class RideHistoryFactsTest {
    private val now = 20L * RideHistoryFacts.DAY_MILLIS

    private fun ride(
        id: String,
        at: Long,
        status: RideLogStatus = RideLogStatus.COMPLETED,
        payout: Double? = 200.0,
        fuel: Double? = 30.0,
        maintenance: Double? = 20.0,
        other: Double? = 10.0,
        minutes: Double? = 60.0,
        km: Double? = 25.0,
    ) = RideHistoryRecord(
        id = id,
        provider = RideLogProvider.UBER,
        status = status,
        recordedAtEpochMillis = at,
        actualDriverPayoutEgp = payout,
        actualFuelCostEgp = fuel,
        actualMaintenanceCostEgp = maintenance,
        actualOtherCostsEgp = other,
        actualDurationMinutes = minutes,
        actualTotalDistanceKm = km,
    )

    @Test
    fun rollingWindowsSumOnlyTheirOwnCompletedRides() {
        val records = listOf(
            ride("a", now - 1_000L),
            ride("b", now - 3 * RideHistoryFacts.DAY_MILLIS, payout = 150.0, fuel = 30.0, maintenance = 15.0, other = 5.0, minutes = 30.0, km = 10.0),
            ride("c", now - 10 * RideHistoryFacts.DAY_MILLIS, payout = 100.0, fuel = 0.0, maintenance = 0.0, other = 0.0),
        )
        val (day, week, all) = RideHistoryFacts.windows(records, now)

        assertEquals(1, day.completedCount)
        assertEquals(140.0, day.netTotalEgp!!, 1e-9)
        assertEquals(140.0, day.netPerHourEgp!!, 1e-9)
        assertEquals(25.0, day.distanceKm!!, 1e-9)

        assertEquals(2, week.completedCount)
        assertEquals(240.0, week.netTotalEgp!!, 1e-9)
        assertEquals(160.0, week.netPerHourEgp!!, 1e-9) // 240 EGP over 90 minutes

        assertEquals(3, all.completedCount)
        assertEquals(340.0, all.netTotalEgp!!, 1e-9)
    }

    @Test
    fun theDayBoundaryIsExclusiveAndTheFutureIsIgnored() {
        val atEdge = ride("edge", now - RideHistoryFacts.DAY_MILLIS)
        val justInside = ride("in", now - RideHistoryFacts.DAY_MILLIS + 1)
        val future = ride("future", now + 1)

        val day = RideHistoryFacts.windows(listOf(atEdge, justInside, future), now)[0]
        val week = RideHistoryFacts.windows(listOf(atEdge, justInside, future), now)[1]

        assertEquals(1, day.completedCount)
        assertEquals(2, week.completedCount)
        assertEquals(2, RideHistoryFacts.windows(listOf(atEdge, justInside, future), now)[2].completedCount)
    }

    @Test
    fun missingCostsAreNeverTreatedAsZero() {
        val records = listOf(
            ride("full", now - 10),
            ride("no-fuel", now - 20, fuel = null, payout = 999.0),
        )
        val day = RideHistoryFacts.windows(records, now)[0]

        assertEquals(2, day.completedCount)
        assertEquals(1, day.completedWithNetCount)
        assertEquals(140.0, day.netTotalEgp!!, 1e-9)
        val text = RideHistoryFacts.describe(day)
        assertTrue(text, text.contains("من 1 رحلة مكتملة التكاليف فقط"))
        assertFalse(text.contains("999"))
    }

    @Test
    fun aWindowWhereNoRideHasAFullNetSaysSoInsteadOfReportingZero() {
        val day = RideHistoryFacts.windows(listOf(ride("x", now - 10, other = null)), now)[0]

        assertNull(day.netTotalEgp)
        assertNull(day.netPerHourEgp)
        assertTrue(RideHistoryFacts.describe(day).contains("الصافي غير محسوب"))
    }

    @Test
    fun hourlyRateUsesOnlyRidesThatHaveBothANetAndADuration() {
        val records = listOf(
            ride("timed", now - 10, minutes = 60.0),
            ride("untimed", now - 20, minutes = null, payout = 1_000.0),
            ride("zero", now - 30, minutes = 0.0, payout = 1_000.0),
        )
        val day = RideHistoryFacts.windows(records, now)[0]

        assertEquals(1, day.netPerHourRideCount)
        assertEquals(140.0, day.netPerHourEgp!!, 1e-9)
    }

    @Test
    fun onlyCompletedRidesCountForMoney() {
        val records = RideLogStatus.values().filter { it != RideLogStatus.COMPLETED }
            .map { ride(it.name, now - 10, status = it, payout = 500.0) }
        val windows = RideHistoryFacts.windows(records, now)

        assertTrue(windows.all { it.completedCount == 0 && it.netTotalEgp == null })
        assertTrue(RideHistoryFacts.describe(windows).isEmpty())
    }

    @Test
    fun descriptionsNeverExposeIdsZonesOrOfferIds() {
        val record = ride("SECRET-RIDE-ID", now - 10).copy(zoneId = "SECRET-ZONE", sourceOfferId = "SECRET-OFFER")
        val text = RideHistoryFacts.describe(RideHistoryFacts.windows(listOf(record), now)).joinToString("\n")

        assertTrue(text.isNotBlank())
        assertFalse(text.contains("SECRET"))
    }

    @Test
    fun invalidArgumentsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { RideHistoryFacts.window("w", emptyList(), -1L, 1L) }
        assertThrows(IllegalArgumentException::class.java) { RideHistoryFacts.window("w", emptyList(), 0L, 0L) }
    }

    @Test
    fun anEmptyHistoryYieldsNoLines() {
        assertTrue(RideHistoryFacts.describe(RideHistoryFacts.windows(emptyList(), now)).isEmpty())
        assertNotNull(RideHistoryFacts.window("w", emptyList(), now, null))
    }

    @Test
    fun randomLedgersAgreeWithAnIndependentSum() {
        val random = java.util.Random(20261222L)
        repeat(500) { case ->
            val records = (0 until random.nextInt(30)).map { index ->
                val payout = random.nextInt(500).toDouble()
                val fuel = random.nextInt(60).toDouble()
                ride(
                    id = "r$index",
                    at = now - random.nextInt(30 * 24 * 60) * 60_000L,
                    status = RideLogStatus.values()[random.nextInt(RideLogStatus.values().size)],
                    payout = payout,
                    fuel = fuel,
                    maintenance = 0.0,
                    other = if (random.nextInt(5) == 0) null else 0.0,
                    minutes = (1 + random.nextInt(90)).toDouble(),
                )
            }
            val week = RideHistoryFacts.windows(records, now)[1]
            val inside = records.filter {
                it.status == RideLogStatus.COMPLETED && it.recordedAtEpochMillis > now - RideHistoryFacts.WEEK_MILLIS
            }
            val withNet = inside.filter { it.actualOtherCostsEgp != null }
            val expected = withNet.sumOf { it.actualDriverPayoutEgp!! - it.actualFuelCostEgp!! }
            assertEquals("case $case", inside.size, week.completedCount)
            assertEquals("case $case", withNet.size, week.completedWithNetCount)
            if (withNet.isEmpty()) assertNull(week.netTotalEgp) else assertEquals("case $case", expected, week.netTotalEgp!!, 1e-6)
        }
    }
}
