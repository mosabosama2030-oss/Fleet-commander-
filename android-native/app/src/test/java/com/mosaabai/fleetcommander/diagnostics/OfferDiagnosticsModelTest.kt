package com.mosaabai.fleetcommander.diagnostics

import com.mosaabai.fleetcommander.notifications.OfferReaderInputs
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The diagnostics screen's answer, checked on the shapes a real phone produces:
 * everything on, one switch off, and the confusing case where everything is on
 * and still nothing was read.
 */
class OfferDiagnosticsModelTest {

    private val cairo: ZoneId = ZoneId.of("Africa/Cairo")
    private val now: Long = at(6, 40, 0)

    private val allGood = OfferReaderInputs(
        accessibilityEnabled = true,
        notificationAccessEnabled = true,
        overlayGranted = true,
        notificationsGranted = true,
        serviceRunning = true,
        vehicleProfileReady = true,
    )

    private fun at(hour: Int, minute: Int, second: Int): Long =
        ZonedDateTime.of(2027, 1, 2, hour, minute, second, 0, cairo).toInstant().toEpochMilli()

    private fun offer(
        id: String,
        minutesAgo: Int,
        fare: Double? = 45.0,
        system: RideProviderSystem = RideProviderSystem.UBER,
        status: RideOfferParseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
    ) = RideOfferEvent(
        id = id,
        provider = RideProvider.UBER,
        sourcePackage = RideProvider.UBER.packageName,
        receivedAtEpochMillis = now - minutesAgo * 60_000L,
        fareAmount = fare,
        currency = "EGP",
        distanceKm = 8.4,
        distanceMeaning = RideDistanceMeaning.TRIP,
        pickup = null,
        destination = null,
        parseStatus = status,
        system = system,
        pickupEtaMinutes = 3.0,
        pickupDistanceKm = 1.2,
        tripDurationMinutes = 13.0,
        tripDistanceKm = 8.4,
    )

    private fun inputs(
        reader: OfferReaderInputs = allGood,
        offers: List<RideOfferEvent> = listOf(offer("a", 2), offer("b", 9)),
        inboxError: String? = null,
        rideApps: List<RideAppFact> = listOf(
            RideAppFact(RideProvider.UBER.packageName, "Uber Driver", RideAppPresence.INSTALLED, "4.300.0"),
            RideAppFact(RideProvider.DIDI.packageName, "DiDi Captain", RideAppPresence.INSTALLED, "7.10.78"),
        ),
        accessibilityRegistered: Boolean? = true,
        accessibilityBound: Boolean? = true,
    ) = DiagnosticsInputs(
        nowEpochMillis = now,
        deviceText = "vivo Y28 · Android 12 (API 31)",
        appText = "0.1.0 (1)",
        readerInputs = reader,
        accessibilityRegistered = accessibilityRegistered,
        accessibilityBound = accessibilityBound,
        rideApps = rideApps,
        offers = offers,
        liveVerdictLine = null,
        inboxError = inboxError,
        lastError = null,
        zone = cairo,
    )

    @Test
    fun everythingOnWithOffersSaysWorkingAndListsNewestFirst() {
        val report = OfferDiagnosticsPolicy.build(inputs()) { DiagnosticVerdict("خد · 62 ج/ساعة", DiagnosticTone.GREEN) }

        assertTrue(report.headlineArabic.contains("شغال"))
        assertEquals(0, report.missingCount)
        assertEquals(2, report.offers.size)
        assertEquals("06:38:00", report.offers.first().timeText)
        assertEquals("خد · 62 ج/ساعة", report.offers.first().verdictText)
        assertEquals(DiagnosticTone.GREEN, report.offers.first().tone)
        assertTrue(report.conclusionArabic.contains("السلسلة كاملة"))
    }

    @Test
    fun aClosedAccessibilityServiceIsTheConclusion() {
        val report = OfferDiagnosticsPolicy.build(inputs(reader = allGood.copy(accessibilityEnabled = false)))

        assertTrue(report.headlineArabic.contains("مش شغال"))
        assertEquals(1, report.missingCount)
        assertTrue(report.conclusionArabic.contains("خدمة قراءة الشاشة"))
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_ACCESSIBILITY }
        assertEquals(DiagnosticState.MISSING, check.state)
        assertEquals("✕", check.symbol)
        assertNotNull(check.detailArabic)
    }

    @Test
    fun aServiceTheSystemDoesNotListIsMissingNotMerelyUnset() {
        val report = OfferDiagnosticsPolicy.build(inputs(accessibilityRegistered = false))
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_ACCESSIBILITY }
        assertEquals(DiagnosticState.MISSING, check.state)
        assertTrue(check.detailArabic!!.contains("النظام مش شايفها"))
    }

    @Test
    fun everythingOnAndNothingReadBlamesTheEventPathNotThePermissions() {
        val report = OfferDiagnosticsPolicy.build(inputs(offers = emptyList()))

        assertEquals(0, report.missingCount)
        assertEquals("الصلاحيات مفتوحة ومفيش عرض اتقرأ", report.headlineArabic)
        assertEquals(OfferDiagnosticsPolicy.NO_EVENTS_CONCLUSION, report.conclusionArabic)
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_EVENTS }
        assertEquals(DiagnosticState.MISSING, check.state)
        assertEquals("مفيش ولا حدث", check.valueArabic)
        // No event is the outcome of a missing switch, not one more switch to fix.
        assertFalse(check.countsAsBlocker)
    }

    @Test
    fun anUnreadableInboxIsSaidOutLoudAndLeavesNoRows() {
        val report = OfferDiagnosticsPolicy.build(inputs(offers = emptyList(), inboxError = "integrity check failed"))

        assertTrue(report.conclusionArabic.contains("integrity check failed"))
        assertTrue(report.offers.isEmpty())
        assertEquals(DiagnosticState.UNKNOWN, report.checks.first { it.id == OfferDiagnosticsPolicy.ID_EVENTS }.state)
    }

    @Test
    fun theTableStopsAtTwentyAndKeepsTheNewest() {
        val many = (1..25).map { offer("offer-$it", minutesAgo = it) }
        val report = OfferDiagnosticsPolicy.build(inputs(offers = many))

        assertEquals(OfferDiagnosticsPolicy.MAX_OFFER_ROWS, report.offers.size)
        assertEquals("06:39:00", report.offers.first().timeText)
        assertEquals("06:20:00", report.offers.last().timeText)
    }

    @Test
    fun aRideAppThatCannotBeSeenIsUnknownNotMissing() {
        val report = OfferDiagnosticsPolicy.build(
            inputs(
                rideApps = listOf(
                    RideAppFact(RideProvider.UBER.packageName, "Uber Driver", RideAppPresence.INSTALLED, "4.300.0"),
                    RideAppFact(RideProvider.DIDI.packageName, "DiDi Captain", RideAppPresence.NOT_VISIBLE),
                ),
            ),
        )
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_RIDE_APPS }
        assertEquals(DiagnosticState.UNKNOWN, check.state)
        assertTrue(check.detailArabic!!.contains("queries"))
        assertEquals(0, report.missingCount)
    }

    @Test
    fun aRideAppThatIsReallyGoneIsMissing() {
        val report = OfferDiagnosticsPolicy.build(
            inputs(
                rideApps = listOf(
                    RideAppFact(RideProvider.UBER.packageName, "Uber Driver", RideAppPresence.NOT_FOUND),
                    RideAppFact(RideProvider.DIDI.packageName, "DiDi Captain", RideAppPresence.INSTALLED, "7.10.78"),
                ),
            ),
        )
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_RIDE_APPS }
        assertEquals(DiagnosticState.MISSING, check.state)
        assertEquals(1, report.missingCount)
    }

    @Test
    fun aPartialReadAndAMissingVerdictAreBothVisible() {
        val report = OfferDiagnosticsPolicy.build(
            inputs(offers = listOf(offer("partial", 3, fare = null, status = RideOfferParseStatus.DETECTED_PARTIAL))),
        ) { null }
        val row = report.offers.single()

        assertTrue(row.partial)
        assertEquals("—", row.fareText)
        assertEquals("—", row.verdictText)
        assertEquals(DiagnosticTone.GREY, row.tone)
    }

    @Test
    fun theDistanceLineKeepsBothLegsApart() {
        val report = OfferDiagnosticsPolicy.build(inputs(offers = listOf(offer("a", 1))))
        assertEquals("استلام 1.2 · رحلة 8.4 كم", report.offers.single().distanceText)
    }

    @Test
    fun theCopiedTextCarriesEverySectionTheDriverNeedsToPaste() {
        val report = OfferDiagnosticsPolicy.build(
            inputs(offers = listOf(offer("a", 4))),
        ) { DiagnosticVerdict("سيب · 12 ج/ساعة", DiagnosticTone.RED) }

        val text = report.plainText()
        assertTrue(text.startsWith(DiagnosticsReport.COPY_MARKER))
        assertTrue(text.contains("com.ubercab.driver"))
        assertTrue(text.contains("45.0 ج.م"))
        assertTrue(text.contains("سيب · 12 ج/ساعة"))
        assertTrue(text.contains("آخر خطأ: مفيش خطأ مسجّل"))
        assertTrue(text.contains("vivo Y28"))
        assertTrue(text.contains("خدمة قراءة الشاشة: مفعّلة"))
    }

    @Test
    fun theCopiedTextSaysThereWereNoEventsInsteadOfPrintingAnEmptyTable() {
        val report = OfferDiagnosticsPolicy.build(inputs(offers = emptyList()))
        assertTrue(report.plainText().contains("مفيش حدث قراءة واحد في المخزن"))
    }

    @Test
    fun timeTextFollowsTheZoneItIsGiven() {
        assertEquals("06:12:44", DiagnosticClock.timeText(at(6, 12, 44), cairo))
        assertEquals("2027-01-02 06:12:44", DiagnosticClock.dateTimeText(at(6, 12, 44), cairo))
        assertEquals("دلوقتي", DiagnosticClock.relative(now, now - 30_000))
        assertEquals("منذ 5 دقيقة", DiagnosticClock.relative(now, now - 5 * 60_000))
        assertEquals("منذ 2 ساعة", DiagnosticClock.relative(now, now - 2 * 3_600_000))
        assertEquals("منذ 3 يوم", DiagnosticClock.relative(now, now - 3 * 86_400_000L))
        assertTrue(DiagnosticClock.relative(now, now + 60_000).contains("مستقبلي"))
    }

    @Test
    fun theErrorLogKeepsTheNewestAndNeverGrows() {
        OfferReaderErrorLog.clear()
        repeat(OfferReaderErrorLog.MAX_ENTRIES + 3) { index ->
            OfferReaderErrorLog.record("مصدر $index", "خطأ رقم $index", atEpochMillis = now + index, zone = cairo)
        }
        assertEquals(OfferReaderErrorLog.MAX_ENTRIES, OfferReaderErrorLog.all().size)
        assertEquals("خطأ رقم ${OfferReaderErrorLog.MAX_ENTRIES + 2}", OfferReaderErrorLog.latest()!!.message)
        OfferReaderErrorLog.clear()
        assertNull(OfferReaderErrorLog.latest())
    }

    @Test
    fun aRecordedErrorIsReportedOnTheScreenAndInTheCopy() {
        OfferReaderErrorLog.clear()
        OfferReaderErrorLog.record("قارئ العروض", "SecurityException: not allowed", atEpochMillis = now, zone = cairo)
        val report = OfferDiagnosticsPolicy.build(
            DiagnosticsInputs(
                nowEpochMillis = now,
                deviceText = "vivo Y28 · Android 12 (API 31)",
                appText = "0.1.0 (1)",
                readerInputs = allGood,
                offers = listOf(offer("a", 1)),
                lastError = OfferReaderErrorLog.latest(),
                zone = cairo,
            ),
        )

        assertEquals("06:40:00", report.lastError!!.timeText)
        assertTrue(report.plainText().contains("SecurityException: not allowed"))
        OfferReaderErrorLog.clear()
    }

    @Test
    fun aStoppedServiceIsItsOwnMissingLine() {
        val report = OfferDiagnosticsPolicy.build(inputs(reader = allGood.copy(serviceRunning = false)))
        val check = report.checks.first { it.id == OfferDiagnosticsPolicy.ID_SERVICE }
        assertEquals(DiagnosticState.MISSING, check.state)
        assertEquals("واقفة", check.valueArabic)
        assertTrue(report.conclusionArabic.contains("خدمة الحكم"))
        assertFalse(report.offers.isEmpty())
    }
}
