package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfferReaderReadinessTest {

    private val allGood = OfferReaderInputs(
        accessibilityEnabled = true,
        notificationAccessEnabled = true,
        overlayGranted = true,
        notificationsGranted = true,
        serviceRunning = true,
        vehicleProfileReady = true,
    )

    @Test
    fun everythingOnMeansReadyAndSaysSo() {
        val readiness = OfferReaderReadinessPolicy.evaluate(allGood)
        assertTrue(readiness.ready)
        assertTrue(readiness.blockers.isEmpty())
        assertTrue(readiness.headlineArabic.contains("شغال"))
        assertTrue(readiness.diagnosticLine.contains("blockers=none"))
    }

    @Test
    fun aStoppedServiceIsNamedNotSilent() {
        val readiness = OfferReaderReadinessPolicy.evaluate(allGood.copy(serviceRunning = false))
        assertFalse(readiness.ready)
        assertEquals(listOf(OfferReaderBlocker.SERVICE), readiness.blockers)
        assertTrue(readiness.detailLinesArabic.single().contains("شغّل قارئ العروض"))
        assertTrue(readiness.headlineArabic.contains("مش شغال"))
    }

    @Test
    fun missingNotificationAccessIsItsOwnBlocker() {
        val readiness = OfferReaderReadinessPolicy.evaluate(allGood.copy(notificationAccessEnabled = false))
        assertEquals(listOf(OfferReaderBlocker.NOTIFICATION_ACCESS), readiness.blockers)
        assertTrue(readiness.detailLinesArabic.single().contains("الوصول للإشعارات"))
    }

    @Test
    fun everyBlockerHasItsOwnLineInAFixedOrder() {
        val readiness = OfferReaderReadinessPolicy.evaluate(
            OfferReaderInputs(
                accessibilityEnabled = false,
                notificationAccessEnabled = false,
                overlayGranted = false,
                notificationsGranted = false,
                serviceRunning = false,
                vehicleProfileReady = false,
            ),
        )
        assertEquals(6, readiness.blockers.size)
        assertEquals(
            listOf(
                OfferReaderBlocker.ACCESSIBILITY,
                OfferReaderBlocker.NOTIFICATION_ACCESS,
                OfferReaderBlocker.OVERLAY,
                OfferReaderBlocker.NOTIFICATIONS,
                OfferReaderBlocker.SERVICE,
                OfferReaderBlocker.VEHICLE_PROFILE,
            ),
            readiness.blockers,
        )
        assertEquals(6, readiness.detailLinesArabic.size)
        assertEquals(6, readiness.detailLinesArabic.distinct().size)
    }

    @Test
    fun theDiagnosticLineCarriesEverySwitch() {
        val readiness = OfferReaderReadinessPolicy.evaluate(
            allGood.copy(overlayGranted = false, vehicleProfileReady = false),
        )
        assertTrue(readiness.diagnosticLine.startsWith("FC-OFFER-READER"))
        assertTrue(readiness.diagnosticLine.contains("overlay=false"))
        assertTrue(readiness.diagnosticLine.contains("profile=false"))
        assertTrue(readiness.diagnosticLine.contains("blockers=OVERLAY,VEHICLE_PROFILE"))
    }
}
