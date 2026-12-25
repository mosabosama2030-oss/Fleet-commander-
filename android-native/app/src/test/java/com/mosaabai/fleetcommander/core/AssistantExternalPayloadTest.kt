package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.ai.ExternalPromptPrivacyPolicy
import com.mosaabai.fleetcommander.operations.RideHistoryFacts
import com.mosaabai.fleetcommander.operations.RideHistoryRecord
import com.mosaabai.fleetcommander.operations.RideLogProvider
import com.mosaabai.fleetcommander.operations.RideLogStatus
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The only thing that may accompany the current prompt to a live provider is the opt-in ride-history
 * block. It must (a) contain nothing but those aggregates and (b) never be rejected by
 * [ExternalPromptPrivacyPolicy] (PR #172), otherwise every earnings question would fail once the
 * captain switched sharing on.
 */
class AssistantExternalPayloadTest {
    private val now = 40L * RideHistoryFacts.DAY_MILLIS
    private val prompts = listOf(
        "دخلي النهارده كام؟",
        "كام صافي الأسبوع ده؟",
        "أداء شغلي في آخر 7 أيام عامل إزاي؟",
        "ايراد ومصاريف الشهر",
        "هل أنا بكسب أكتر على أوبر ولا ديدي؟",
    )

    private fun block(rides: List<RideHistoryRecord>): String = FleetOperationalContext.build(
        nowEpochMillis = now,
        activeShift = null,
        latestOffer = null,
        vehicleProfile = null,
        rideHistory = rides,
        includeRideHistory = true,
    )

    private fun randomRide(random: Random, index: Int): RideHistoryRecord {
        fun maybe(max: Double): Double? =
            if (random.nextInt(5) == 0) null else Math.round(random.nextDouble() * max * 100.0) / 100.0
        return RideHistoryRecord(
            id = "RIDE-$index-${random.nextInt(1_000_000)}",
            provider = RideLogProvider.values()[random.nextInt(RideLogProvider.values().size)],
            status = if (random.nextInt(6) == 0) RideLogStatus.values()[random.nextInt(RideLogStatus.values().size)] else RideLogStatus.COMPLETED,
            recordedAtEpochMillis = now - (random.nextDouble() * 38.0 * RideHistoryFacts.DAY_MILLIS).toLong(),
            actualDriverPayoutEgp = maybe(2_500.0),
            actualTotalDistanceKm = maybe(180.0),
            actualDurationMinutes = maybe(240.0),
            actualFuelCostEgp = maybe(400.0),
            actualMaintenanceCostEgp = maybe(150.0),
            actualOtherCostsEgp = maybe(100.0),
            sourceOfferId = "OFFER-${random.nextInt(1_000_000)}",
            zoneId = "ZONE-${random.nextInt(1_000)}",
        )
    }

    @Test
    fun theOptInBlockIsNeverRejectedByThePrivacyGuardAcrossRandomLedgers() {
        val random = Random(20261225L)
        var nonEmpty = 0
        repeat(2_000) { round ->
            val rides = List(random.nextInt(60)) { randomRide(random, it) }
            val context = block(rides)
            if (context.isNotBlank()) nonEmpty++
            prompts.forEach { prompt ->
                val payload = FleetOperationalContext.attach(prompt, context)
                assertNull(
                    "round=$round blocked by ${ExternalPromptPrivacyPolicy.violationCode(payload)}:\n$payload",
                    ExternalPromptPrivacyPolicy.violationCode(payload),
                )
            }
        }
        assertTrue("the property must exercise real blocks, not only empty ledgers", nonEmpty > 500)
    }

    @Test
    fun theBlockCarriesNoIdentifiersOrNonHistoryContext() {
        val rides = listOf(
            RideHistoryRecord(
                id = "SECRET-RIDE-ID",
                provider = RideLogProvider.UBER,
                status = RideLogStatus.COMPLETED,
                recordedAtEpochMillis = now - 60_000L,
                actualDriverPayoutEgp = 200.0,
                actualFuelCostEgp = 30.0,
                actualMaintenanceCostEgp = 20.0,
                actualOtherCostsEgp = 10.0,
                actualDurationMinutes = 60.0,
                actualTotalDistanceKm = 25.0,
                sourceOfferId = "SECRET-OFFER",
                zoneId = "SECRET-ZONE",
            ),
        )
        val payload = FleetOperationalContext.attach("دخلي كام؟", block(rides))
        listOf("SECRET-RIDE-ID", "SECRET-OFFER", "SECRET-ZONE").forEach { assertFalse(it, payload.contains(it)) }
        assertFalse("no shift line", payload.contains("الشيفت"))
        assertFalse("no offer line", payload.contains("آخر إشارة عرض"))
        assertFalse("no vehicle line", payload.contains("إعدادات السيارة"))
        assertTrue(payload.endsWith("سؤال السائق: دخلي كام؟"))
    }

    @Test
    fun anEmptyLedgerSendsExactlyTheCurrentPrompt() {
        assertEquals("دخلي كام؟", FleetOperationalContext.attach("دخلي كام؟", block(emptyList())))
    }

    private val unrelated = listOf("إزاي أغيّر زيت الفتيص؟", "إيه أحسن وقت للزحمة؟", "اشرحلي معنى الصافي", "ازيك")

    @Test
    fun theLivePayloadIsThePromptAloneUnlessRoutingAttachesTheOptInTotals() {
        val random = Random(20261226L)
        var attached = 0
        var plain = 0
        repeat(5_000) { round ->
            val prompt = (prompts + unrelated)[random.nextInt(prompts.size + unrelated.size)]
            val live = random.nextBoolean()
            val sharing = random.nextBoolean()
            val rides = List(random.nextInt(30)) { randomRide(random, it) }
            val routing = AssistantDataSharing.decide(prompt, live, sharing)
            val payload = AssistantDataSharing.externalPayload(prompt, routing, rides, now)

            if (payload.userText != prompt.trim()) {
                // anything beyond the bare prompt requires the explicit opt-in, a live model and an earnings-type question
                assertTrue("round=$round", routing.attachRideHistory && live && sharing)
                assertTrue("round=$round", payload.attachedFacts.isNotBlank())
                attached++
            } else {
                assertTrue("round=$round", payload.attachedFacts.isBlank())
                plain++
            }
            if (!sharing || !live) assertEquals("round=$round", prompt.trim(), payload.userText)
            assertNull("round=$round", ExternalPromptPrivacyPolicy.violationCode(payload.userText))
        }
        assertTrue("both outcomes must be exercised (attached=$attached, plain=$plain)", attached > 100 && plain > 100)
    }
}
