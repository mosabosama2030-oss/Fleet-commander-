package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideIntakePolicyTest {

    @Test
    fun defaultsCoverUberAndTheDidiAppThatHostsWasalnyAndFlex() {
        val allowed = RideIntakePolicy.allowedPackages()
        assertTrue(allowed.contains("com.ubercab.driver"))
        assertTrue(allowed.contains("com.didiglobal.driver"))
        assertEquals(2, allowed.size)
    }

    @Test
    fun anExtraAppCanBeAddedWithoutABuildAndBadInputIsRejected() {
        assertNull(RideIntakePolicy.normalizePackage(""))
        assertNull(RideIntakePolicy.normalizePackage("not a package"))
        assertNull(RideIntakePolicy.normalizePackage("com.ubercab.driver"))
        assertEquals("com.example.driver", RideIntakePolicy.normalizePackage("  COM.Example.Driver "))

        val allowed = RideIntakePolicy.allowedPackages(extraPackages = setOf("com.example.driver", "bad value"))
        assertTrue(allowed.contains("com.example.driver"))
        assertTrue(allowed.contains("com.didiglobal.driver"))
        assertEquals(3, allowed.size)
    }

    @Test
    fun providerResolutionIsExact() {
        assertEquals(RideProvider.DIDI, RideIntakePolicy.providerFor("com.didiglobal.driver"))
        assertEquals(RideProvider.UBER, RideIntakePolicy.providerFor("com.ubercab.driver"))
        assertNull(RideIntakePolicy.providerFor("com.didiglobal.driver.evil"))
        assertNull(RideIntakePolicy.providerFor(null))
    }
}
