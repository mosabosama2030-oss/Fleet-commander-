package com.mosaabai.fleetcommander.settings

import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictAction
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The figures the captain gave, followed all the way to a verdict.
 *
 * This is the "out of the box" promise: a fresh install already carries his
 * numbers, and the first offer he reads gets خد or سيب — not «بيانات ناقصة».
 */
class VehicleSetupDefaultsSeedTest {

    @Test
    fun theDefaultProfileIsReadyWithoutTheCaptainTouchingAnything() {
        val assessment = VehicleSetupCalculator.assess(VehicleSetup.DEFAULTS)
        assertTrue("defaults must be a complete profile: ${assessment.issues}", assessment.ready)
        assertNotNull(assessment.numbers)
    }

    @Test
    fun theDefaultProfileCarriesHisOwnNumbers() {
        val numbers = requireNotNull(VehicleSetupCalculator.assess(VehicleSetup.DEFAULTS).numbers)
        // His own share is 1000 over 8 hours; the gross he must bill also carries the
        // 500 rent and the fuel for the 200 allowed kilometres.
        assertEquals(125.0, numbers.netPerHourEgp, 0.01)
        assertTrue(numbers.requiredGrossPerHourEgp > 200.0)
        assertTrue(numbers.fuelCostPerKmEgp in 1.2..1.7)
        assertEquals(1000.0, VehicleSetup.DEFAULTS.netTargetEgpPerShift!!, 0.01)
        assertEquals(500.0, VehicleSetup.DEFAULTS.rentEgpPerShift!!, 0.01)
        assertEquals(200.0, VehicleSetup.DEFAULTS.allowedKmPerShift!!, 0.01)
        assertEquals(8.0, VehicleSetup.DEFAULTS.shiftHours!!, 0.01)
    }

    @Test
    fun theDefaultProfileBecomesAnOperatingProfileWithZeroMaintenance() {
        val profile = requireNotNull(VehicleSetup.DEFAULTS.toOperatingProfile(0L))
        assertEquals(0.0, profile.maintenanceCostEgpPerKm ?: -1.0, 0.0001)
        val blended = profile.blendedFuelCostEgpPerKm
        assertNotNull(blended)
        assertTrue(blended!! in 1.2..1.7)
        assertNotNull(profile.minimumNetPerHourEgp)
    }

    @Test
    fun aRealWasalnyOfferGetsAVerdictFromThoseDefaults() {
        val profile = requireNotNull(VehicleSetup.DEFAULTS.toOperatingProfile(0L))
        val context = LiveVerdictContext(
            blendedFuelCostEgpPerKm = profile.blendedFuelCostEgpPerKm,
            maintenanceCostEgpPerKm = profile.maintenanceCostEgpPerKm,
            otherCostEgp = 0.0,
            targetNetPerHourEgp = profile.minimumNetPerHourEgp,
            targetNetPerKmEgp = profile.minimumNetPerKmEgp,
        )
        val offer = RideOfferParser.parseAll(
            provider = RideProvider.DIDI,
            title = null,
            body = """
                واصلني · نقدًا
                76.20 ج.م.
                عمولة 8.00%
                4 د (1.2 كم)
                11 د (5.4 كم)
            """.trimIndent(),
            receivedAtEpochMillis = 1_000L,
            stableId = "seed-verdict",
            screenContext = true,
        ).single()

        val verdict = LiveOfferVerdictEngine.evaluate(offer, context)
        assertNotEquals(
            "the whole point: a real offer must not come back as missing data",
            LiveVerdictAction.NEEDS_DATA,
            verdict.action,
        )
        assertTrue(verdict.headlineArabic in setOf("خد", "سيب", "استنى"))
        assertNotNull(verdict.netPerHourEgp)
        assertTrue(verdict.reasonArabic.contains("الصيانة ٠"))
    }
}
