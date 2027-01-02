package com.mosaabai.fleetcommander.commandcenter

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandCenterModelTest {

    @Test
    fun theRoomShowsTheSixReferenceDistricts() {
        assertEquals(6, CairoDemandDemo.zones.size)
        assertEquals("مدينة نصر", CairoDemandDemo.zones.first().name)
        assertEquals(28, CairoDemandDemo.totalCars)
        assertTrue(CairoDemandDemo.zones.all { it.demo })
    }

    @Test
    fun theTopSurgeFilterSortsAndSaysSo() {
        val result = CairoDemandDemo.filter(DemandFilter.TOP_SURGE)
        assertEquals(6, result.zones.size)
        assertEquals(listOf(3.2, 2.8, 2.5, 2.2, 1.9, 1.8), result.zones.map { it.surge })
        assertTrue(result.captionArabic.contains("أعلى Surge"))
    }

    @Test
    fun eachPlatformFilterKeepsItsOwnZones() {
        val didi = CairoDemandDemo.filter(DemandFilter.DIDI)
        val uber = CairoDemandDemo.filter(DemandFilter.UBER)
        assertTrue(didi.zones.none { it.lean == DemandPlatform.UBER })
        assertTrue(uber.zones.none { it.lean == DemandPlatform.DIDI })
        assertEquals(CairoDemandDemo.zones.size, CairoDemandDemo.filter(DemandFilter.ALL).zones.size)
        assertTrue(didi.zones.map { it.id }.contains("nasr"))
        assertTrue(uber.zones.map { it.id }.contains("tagamoa"))
    }

    @Test
    fun theNetCalculatorTakesFuelAndThePlatformCutOut() {
        val breakdown = NetCalculator.breakdown()
        assertEquals(332.2, breakdown.effectiveFareEgp, 0.01)
        assertEquals(19.8, breakdown.fuelEgp, 0.01)
        assertEquals(26.576, breakdown.commissionEgp, 0.01)
        assertEquals(285.82, breakdown.netEgp, 0.01)
    }

    @Test
    fun aZeroSurgeFareStillCostsTheFuel() {
        val breakdown = NetCalculator.breakdown(surge = 0.0)
        assertEquals(0.0, breakdown.commissionEgp, 0.01)
        assertEquals(-19.8, breakdown.netEgp, 0.01)
    }

    @Test
    fun everyAlgorithmRowCarriesAnHonestState() {
        val rows = CommandCenterAlgorithms.rows
        assertEquals(12, rows.size)
        assertEquals(rows.size, rows.map { it.id }.distinct().size)
        assertTrue(rows.all { it.titleArabic.isNotBlank() && it.descriptionArabic.isNotBlank() })
        assertEquals(AlgState.NO_SOURCE, rows.single { it.id == "ALG-12" }.state)
        assertEquals(AlgState.LOCKED_MONEY_RULES, rows.single { it.id == "ALG-04" }.state)
        assertEquals(AlgState.DETERMINISTIC, rows.single { it.id == "ALG-07" }.state)
    }

    @Test
    fun theDayGoalNeverReportsMoreThanAHundredPercent() {
        assertEquals(0.0, DayGoalDemo(netSoFarEgp = 0.0).progress, 0.0001)
        assertEquals(1.0, DayGoalDemo(netSoFarEgp = 5000.0).progress, 0.0001)
        assertTrue(DayGoalDemo().demo)
    }

    @Test
    fun theDemoRidesAreMarkedAsDemos() {
        assertEquals(3, CommandCenterDemoRides.rides.size)
        assertTrue(CommandCenterDemoRides.rides.all { it.demo })
        assertTrue(CommandCenterDemoRides.rides.all { it.netEgp < it.grossEgp })
    }
}
