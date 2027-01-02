package com.mosaabai.fleetcommander.calibration

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParser
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The calibration screen's rules, exercised on offers the parser actually
 * produces, so a correction is always checked against the real parsed shape.
 */
class OfferCalibrationTest {

    private val context = LiveVerdictContext(
        blendedFuelCostEgpPerKm = 1.5,
        maintenanceCostEgpPerKm = 0.0,
        otherCostEgp = 0.0,
        targetNetPerHourEgp = 187.5,
        targetNetPerKmEgp = 5.0,
    )

    private val wasalnyScreen = """
        Wasalny · نقدًا
        76.20 ج.م.
        شامل رسوم الخدمة
        عمولة 8.00%
        4.88
        3 د (240 م)
        10 محمد سلام، العزب، قسم المطرية، محافظة القاهرة، مصر
        13 د (4.6 كم)
        صيدلية د/ هاني و نيس
    """.trimIndent()

    private fun parsedWasalny(): RideOfferEvent {
        val events = RideOfferParser.parseAll(
            provider = RideProvider.DIDI,
            title = null,
            body = wasalnyScreen,
            receivedAtEpochMillis = 1_000L,
            stableId = "screen",
            screenContext = true,
        )
        return events.first()
    }

    private fun offer(
        fare: Double? = 76.2,
        pickupKm: Double? = 0.24,
        pickupMinutes: Double? = 3.0,
        tripKm: Double? = 4.6,
        tripMinutes: Double? = 13.0,
        commission: Double? = 8.0,
        system: RideProviderSystem = RideProviderSystem.WASALNY,
        bids: List<Double> = emptyList(),
    ) = RideOfferEvent(
        id = "offer-1",
        provider = RideProvider.DIDI,
        sourcePackage = "com.didiglobal.driver",
        receivedAtEpochMillis = 2_000L,
        fareAmount = fare,
        currency = "EGP",
        distanceKm = tripKm,
        distanceMeaning = RideDistanceMeaning.TRIP,
        pickup = null,
        destination = null,
        parseStatus = com.mosaabai.fleetcommander.notifications.RideOfferParseStatus.DETECTED_WITH_DETAILS,
        system = system,
        pickupEtaMinutes = pickupMinutes,
        pickupDistanceKm = pickupKm,
        tripDurationMinutes = tripMinutes,
        tripDistanceKm = tripKm,
        commissionPercentOnScreen = commission,
        bidOptionsEgp = bids,
    )

    @Test
    fun everyReadFieldIsShownWithItsParsedValue() {
        val snapshot = OfferReadSnapshotFactory.from(parsedWasalny())

        assertEquals("76.2", snapshot.valueText(OfferField.FARE))
        assertEquals("0.24", snapshot.valueText(OfferField.PICKUP_DISTANCE_KM))
        assertEquals("3", snapshot.valueText(OfferField.PICKUP_ETA_MINUTES))
        assertEquals("4.6", snapshot.valueText(OfferField.TRIP_DISTANCE_KM))
        assertEquals("13", snapshot.valueText(OfferField.TRIP_DURATION_MINUTES))
        assertEquals("8", snapshot.valueText(OfferField.COMMISSION_PERCENT))
        assertEquals(RideProviderSystem.WASALNY.arabicName, snapshot.valueText(OfferField.SYSTEM))
        assertEquals(OfferReadSnapshot.MISSING_TEXT, snapshot.valueText(OfferField.BID_OPTIONS))
        assertFalse(snapshot.reading(OfferField.BID_OPTIONS).isPresent)
    }

    @Test
    fun aCorrectedFareRebuildsTheOfferAndMovesTheVerdict() {
        val offer = parsedWasalny()
        val before = LiveOfferVerdictEngine.evaluate(offer, context)

        val outcome = OfferCalibrationPolicy.apply(
            offer,
            mapOf(OfferField.FARE to OfferFieldCorrection(OfferField.FARE, "100.16")),
        )
        val after = LiveOfferVerdictEngine.evaluate(outcome.offer, context)

        assertEquals(100.16, outcome.offer.fareAmount!!, 0.001)
        assertEquals("100.16", outcome.normalized[OfferField.FARE])
        assertTrue(outcome.isFullyApplied)
        assertTrue(
            "net per hour must rise with the corrected fare",
            after.netPerHourEgp!! > before.netPerHourEgp!!,
        )
        // Nothing the driver did not touch moves.
        assertEquals(offer.pickupDistanceKm, outcome.offer.pickupDistanceKm)
        assertEquals(offer.tripDistanceKm, outcome.offer.tripDistanceKm)
        assertEquals(offer.commissionPercentOnScreen, outcome.offer.commissionPercentOnScreen)
        assertEquals(offer.system, outcome.offer.system)
    }

    @Test
    fun arabicDigitsAndAUnitAreAcceptedForDistance() {
        val outcome = OfferCalibrationPolicy.apply(
            offer(),
            mapOf(OfferField.TRIP_DISTANCE_KM to OfferFieldCorrection(OfferField.TRIP_DISTANCE_KM, "٥٫٥ كم")),
        )

        assertEquals(5.5, outcome.offer.tripDistanceKm!!, 0.001)
        assertEquals(5.5, outcome.offer.distanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.TRIP, outcome.offer.distanceMeaning)
        assertEquals("5.5", outcome.normalized[OfferField.TRIP_DISTANCE_KM])
    }

    @Test
    fun aPickupLegCorrectionLeavesThePaidLegFieldAlone() {
        val start = offer().copy(distanceMeaning = RideDistanceMeaning.TO_PICKUP, distanceKm = 0.24)
        val outcome = OfferCalibrationPolicy.apply(
            start,
            mapOf(OfferField.TRIP_DISTANCE_KM to OfferFieldCorrection(OfferField.TRIP_DISTANCE_KM, "9")),
        )

        assertEquals(9.0, outcome.offer.tripDistanceKm!!, 0.001)
        assertEquals(0.24, outcome.offer.distanceKm!!, 0.001)
        assertEquals(RideDistanceMeaning.TO_PICKUP, outcome.offer.distanceMeaning)
    }

    @Test
    fun systemAndBidsCanBeCorrectedFromTheCardBadge() {
        val outcome = OfferCalibrationPolicy.apply(
            offer(system = RideProviderSystem.UNKNOWN),
            mapOf(
                OfferField.SYSTEM to OfferFieldCorrection(OfferField.SYSTEM, "فلكس"),
                OfferField.BID_OPTIONS to OfferFieldCorrection(OfferField.BID_OPTIONS, "217، 225، 239"),
            ),
        )

        assertEquals(RideProviderSystem.FLEX, outcome.offer.system)
        assertEquals(listOf(217.0, 225.0, 239.0), outcome.offer.bidOptionsEgp)
        assertEquals("217, 225, 239", outcome.normalized[OfferField.BID_OPTIONS])
    }

    @Test
    fun aTypedValueOutsideTheFieldRangeIsRejectedWithAReason() {
        val start = offer()
        val outcome = OfferCalibrationPolicy.apply(
            start,
            mapOf(
                OfferField.FARE to OfferFieldCorrection(OfferField.FARE, "صفر"),
                OfferField.TRIP_DURATION_MINUTES to OfferFieldCorrection(OfferField.TRIP_DURATION_MINUTES, "5000"),
                OfferField.COMMISSION_PERCENT to OfferFieldCorrection(OfferField.COMMISSION_PERCENT, "90"),
            ),
        )

        assertNotNull(outcome.problems[OfferField.FARE])
        assertNotNull(outcome.problems[OfferField.TRIP_DURATION_MINUTES])
        assertNotNull(outcome.problems[OfferField.COMMISSION_PERCENT])
        assertFalse(outcome.hasCorrections)
        assertFalse(outcome.isFullyApplied)
        assertEquals(start, outcome.offer)
    }

    @Test
    fun anUnknownSystemNameIsRejectedInsteadOfGuessed() {
        val parsed = OfferCalibrationPolicy.parse(OfferField.SYSTEM, "تكسي")

        assertTrue(parsed is OfferCorrectionParse.Invalid)
    }

    @Test
    fun theReferenceLineCarriesTheCorrectionsAndNoScreenText() {
        val start = parsedWasalny()
        val outcome = OfferCalibrationPolicy.apply(
            start,
            mapOf(
                OfferField.TRIP_DISTANCE_KM to OfferFieldCorrection(OfferField.TRIP_DISTANCE_KM, "5.1"),
                OfferField.FARE to OfferFieldCorrection(OfferField.FARE, "80"),
            ),
        )
        val sample = OfferCalibrationPolicy.sample(
            original = start,
            snapshot = OfferReadSnapshotFactory.from(start),
            outcome = outcome,
            verdictBeforeArabic = "استنى · 180 ج/ساعة",
            verdictAfterArabic = "خد · 195 ج/ساعة",
            savedAtEpochMillis = 5_000L,
        )
        val line = sample.referenceLine()

        assertTrue(line.startsWith(OfferCalibrationSample.REFERENCE_VERSION + "|"))
        assertTrue(line.contains("TRIP_DISTANCE_KM=5.1"))
        assertTrue(line.contains("FARE=80"))
        assertEquals(2, sample.corrections.size)
        assertEquals("80", sample.correctedValues[OfferField.FARE])
        assertEquals("13", sample.correctedValues[OfferField.TRIP_DURATION_MINUTES])
        assertFalse(line.contains("صيدلية"))
        assertFalse(line.contains("محمد سلام"))
    }

    @Test
    fun theSampleRoundTripsThroughTheCodec() {
        val start = parsedWasalny()
        val outcome = OfferCalibrationPolicy.apply(
            start,
            mapOf(OfferField.FARE to OfferFieldCorrection(OfferField.FARE, "80")),
        )
        val sample = OfferCalibrationPolicy.sample(
            original = start,
            snapshot = OfferReadSnapshotFactory.from(start),
            outcome = outcome,
            verdictBeforeArabic = "استنى · 180 ج/ساعة",
            verdictAfterArabic = "خد · 195 ج/ساعة",
            savedAtEpochMillis = 5_000L,
        )

        val restored = OfferCalibrationCodec.decode(OfferCalibrationCodec.encode(listOf(sample)))

        assertEquals(1, restored.size)
        assertEquals(sample.sampleId, restored[0].sampleId)
        assertEquals(sample.corrections, restored[0].corrections)
        assertEquals(sample.correctedValues[OfferField.FARE], restored[0].correctedValues[OfferField.FARE])
        assertEquals(sample.verdictAfterArabic, restored[0].verdictAfterArabic)
        assertEquals(sample.snapshot.readings.map { it.valueText }, restored[0].snapshot.readings.map { it.valueText })
        assertEquals(sample.referenceLine(), restored[0].referenceLine())
    }

    @Test
    fun theCodecKeepsTheNewestSamplesWithinItsLimit() {
        val samples = (1..(OfferCalibrationCodec.MAX_SAMPLES + 25)).map { index ->
            OfferCalibrationSample(
                sampleId = "cal-$index",
                offerId = "offer-$index",
                providerName = "DiDi Captain",
                systemBefore = RideProviderSystem.WASALNY,
                systemAfter = RideProviderSystem.WASALNY,
                offerReceivedAtEpochMillis = index.toLong(),
                savedAtEpochMillis = index.toLong(),
                snapshot = OfferReadSnapshotFactory.from(offer()),
                corrections = emptyList(),
                correctedValues = emptyMap(),
                verdictBeforeArabic = "",
                verdictAfterArabic = "",
            )
        }

        val restored = OfferCalibrationCodec.decode(OfferCalibrationCodec.encode(samples))

        assertEquals(OfferCalibrationCodec.MAX_SAMPLES, restored.size)
        assertEquals("cal-${OfferCalibrationCodec.MAX_SAMPLES + 25}", restored.last().sampleId)
    }

    @Test(expected = java.io.IOException::class)
    fun aFileFromAnotherFormatVersionIsRejected() {
        val bytes = OfferCalibrationCodec.encode(emptyList())
        bytes[3] = 9
        OfferCalibrationCodec.decode(bytes)
    }

    @Test
    fun theScreenStateWalksFromReadingToSavedSample() {
        val repository = InMemoryRepository()
        val viewModel = OfferCalibrationViewModel(repository, { context }, { 9_000L })
        viewModel.refresh()

        viewModel.onOffer(parsedWasalny())
        assertEquals("76.2", viewModel.state.valueText(OfferField.FARE))
        assertFalse(viewModel.state.canSave)
        assertNotNull(viewModel.state.verdictBefore)

        viewModel.edit(OfferField.FARE, "100.16")
        assertEquals("100.16", viewModel.state.valueText(OfferField.FARE))
        assertTrue(viewModel.state.isCorrected(OfferField.FARE))
        assertTrue(viewModel.state.canSave)
        assertNotNull(viewModel.state.correctedOffer)

        assertTrue(viewModel.save())
        assertEquals(1, repository.samples.size)
        assertEquals(1, viewModel.state.savedCount)
        assertEquals(9_000L, repository.samples[0].savedAtEpochMillis)
        assertEquals("100.16", repository.samples[0].correctedValues[OfferField.FARE])
    }

    @Test
    fun anInvalidEditBlocksSavingInsteadOfStoringAGuess() {
        val repository = InMemoryRepository()
        val viewModel = OfferCalibrationViewModel(repository, { context }, { 9_000L })
        viewModel.onOffer(offer())

        viewModel.edit(OfferField.TRIP_DISTANCE_KM, "abc")
        assertNotNull(viewModel.state.problemFor(OfferField.TRIP_DISTANCE_KM))
        assertFalse(viewModel.state.canSave)
        assertFalse(viewModel.save())
        assertTrue(repository.samples.isEmpty())
        assertNotNull(viewModel.state.messageArabic)
    }

    @Test
    fun savingWithoutACorrectionIsRefused() {
        val repository = InMemoryRepository()
        val viewModel = OfferCalibrationViewModel(repository, { context }, { 9_000L })
        viewModel.onOffer(offer())

        assertFalse(viewModel.save())
        assertTrue(repository.samples.isEmpty())
    }

    @Test
    fun aNewOfferClearsTheCorrectionsOfThePreviousOne() {
        val viewModel = OfferCalibrationViewModel(InMemoryRepository(), { context }, { 9_000L })
        viewModel.onOffer(offer(fare = 76.2))
        viewModel.edit(OfferField.FARE, "90")
        assertTrue(viewModel.state.hasCorrections)

        viewModel.onOffer(offer(fare = 50.0, bids = listOf(217.0, 225.0)))

        assertFalse(viewModel.state.hasCorrections)
        assertEquals("50", viewModel.state.valueText(OfferField.FARE))
        assertEquals("217 · 225", viewModel.state.valueText(OfferField.BID_OPTIONS))
    }

    @Test
    fun withoutAVerdictContextTheScreenStillShowsTheReadFields() {
        val viewModel = OfferCalibrationViewModel(InMemoryRepository(), { null }, { 9_000L })
        viewModel.onOffer(offer())

        assertEquals("76.2", viewModel.state.valueText(OfferField.FARE))
        assertEquals(OfferCalibrationPolicy.NO_VERDICT_LINE, viewModel.state.verdictBefore)
        assertNull(viewModel.state.reasonAfter)
    }

    private class InMemoryRepository : OfferCalibrationRepository {
        val samples = mutableListOf<OfferCalibrationSample>()

        override fun load(): List<OfferCalibrationSample> = samples.toList()

        override fun append(sample: OfferCalibrationSample): List<OfferCalibrationSample> {
            samples += sample
            return samples.toList()
        }
    }
}
