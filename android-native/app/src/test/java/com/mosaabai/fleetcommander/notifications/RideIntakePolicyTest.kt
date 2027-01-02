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
    fun theAllowlistIsClosedAndBadInputIsRejected() {
        assertNull(RideIntakePolicy.normalizePackage(""))
        assertNull(RideIntakePolicy.normalizePackage("not a package"))
        // A well-formed package the app cannot resolve to a provider is refused, not added.
        assertNull(RideIntakePolicy.normalizePackage("com.example.driver"))
        assertEquals("com.didiglobal.driver", RideIntakePolicy.normalizePackage("  COM.DidiGlobal.Driver "))
        assertEquals(2, RideIntakePolicy.allowedPackages().size)
    }

    @Test
    fun providerResolutionIsExact() {
        assertEquals(RideProvider.DIDI, RideIntakePolicy.providerFor("com.didiglobal.driver"))
        assertEquals(RideProvider.UBER, RideIntakePolicy.providerFor("com.ubercab.driver"))
        assertNull(RideIntakePolicy.providerFor("com.didiglobal.driver.evil"))
        assertNull(RideIntakePolicy.providerFor(null))
    }
}
