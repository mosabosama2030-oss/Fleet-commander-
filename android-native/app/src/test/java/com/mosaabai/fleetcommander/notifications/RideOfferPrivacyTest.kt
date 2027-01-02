package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * The privacy rule for screen-read offers: only fare, distance and time are
 * kept. These tests fail if a rider's place name can reach storage, or a stored
 * offer id, again.
 */
class RideOfferPrivacyTest {

    @Test
    fun storageFormDropsBothRiderPlacesAndKeepsEveryNumber() {
        val onScreen = offer(
            pickup = "10 محمد سلام، العزب، قسم المطرية، محافظة القاهرة، مصر",
            destination = "صيدلية د/ هاني و نيس, شارع مالك عزيبة النخل القاهرة",
        )

        val stored = RideOfferPrivacyPolicy.forStorage(onScreen)

        assertNull(stored.pickup)
        assertNull(stored.destination)
        assertEquals(onScreen.fareAmount, stored.fareAmount)
        assertEquals(onScreen.pickupDistanceKm, stored.pickupDistanceKm)
        assertEquals(onScreen.tripDistanceKm, stored.tripDistanceKm)
        assertEquals(onScreen.pickupEtaMinutes, stored.pickupEtaMinutes)
        assertEquals(onScreen.tripDurationMinutes, stored.tripDurationMinutes)
        assertEquals(onScreen.commissionPercentOnScreen, stored.commissionPercentOnScreen)
        assertEquals(onScreen.bidOptionsEgp, stored.bidOptionsEgp)
        assertEquals(onScreen.id, stored.id)
        assertEquals(onScreen.receivedAtEpochMillis, stored.receivedAtEpochMillis)
    }

    @Test
    fun storageFormIsIdempotentAndLeavesAPlaceFreeOfferUntouched() {
        val clean = offer(pickup = null, destination = null)

        assertFalse(RideOfferPrivacyPolicy.carriesRiderIdentity(clean))
        assertTrue(RideOfferPrivacyPolicy.forStorage(clean) === clean)
        assertTrue(RideOfferPrivacyPolicy.forStorage(RideOfferPrivacyPolicy.forStorage(clean)) === clean)
    }

    @Test
    fun aPlaceNameIsRecognisedAsRiderIdentity() {
        assertTrue(RideOfferPrivacyPolicy.carriesRiderIdentity(offer(pickup = "مدينة نصر", destination = null)))
        assertTrue(RideOfferPrivacyPolicy.carriesRiderIdentity(offer(pickup = null, destination = "التجمع الخامس")))
        assertFalse(RideOfferPrivacyPolicy.carriesRiderIdentity(offer(pickup = "  ", destination = null)))
    }

    @Test
    fun storedOfferIdCannotBeDerivedFromAPlaceName() {
        val first = offer(pickup = "مدينة نصر", destination = "التجمع الخامس")
        val second = offer(pickup = "المعادي", destination = "شبرا الخيمة")

        assertEquals(
            RideOfferPrivacyPolicy.fingerprintInput(first),
            RideOfferPrivacyPolicy.fingerprintInput(second),
        )
        assertEquals(sha256(RideOfferPrivacyPolicy.fingerprintInput(first)), sha256(RideOfferPrivacyPolicy.fingerprintInput(second)))
        assertFalse(RideOfferPrivacyPolicy.fingerprintInput(first).contains("مدينة"))
        assertFalse(RideOfferPrivacyPolicy.fingerprintInput(first).contains("Nasr"))

        val differentFare = first.copy(fareAmount = 91.0)
        assertTrue(
            RideOfferPrivacyPolicy.fingerprintInput(first) != RideOfferPrivacyPolicy.fingerprintInput(differentFare),
        )
    }

    @Test
    fun codecNeverWritesAPlaceNameEvenWhenTheCallerPassesOne() {
        val onScreen = offer(
            pickup = "29 الزهور الزاوية الحمراء قسم الزاوية الحمراء",
            destination = "Al Madboli As 5 Saqayin Abdeen Cairo Governorate 4281014",
        )

        val decoded = RideOfferInboxCodec.decode(RideOfferInboxCodec.encode(listOf(onScreen))).single()

        assertNull(decoded.pickup)
        assertNull(decoded.destination)
        assertEquals(onScreen.fareAmount, decoded.fareAmount)
        assertEquals(onScreen.tripDistanceKm, decoded.tripDistanceKm)
        assertEquals(onScreen.system, decoded.system)
        assertEquals(onScreen.bidOptionsEgp, decoded.bidOptionsEgp)
    }

    @Test
    fun codecRoundTripsEveryStoredField() {
        val stored = RideOfferPrivacyPolicy.forStorage(
            offer(
                pickup = "A",
                destination = "B",
                commissionPercentOnScreen = 8.0,
                fareIncludesServiceFees = true,
                bidOptionsEgp = listOf(217.0, 225.0, 239.0),
            ),
        )

        val decoded = RideOfferInboxCodec.decode(RideOfferInboxCodec.encode(listOf(stored))).single()

        assertEquals(stored, decoded)
    }

    @Test
    fun anInboxWrittenByThePreviousFormatIsRejectedRatherThanRead() {
        val legacy = ByteArrayOutputStream().use { bytes ->
            DataOutputStream(bytes).use { data ->
                data.writeInt(2) // version 2 still carried the place names
                data.writeInt(0)
            }
            bytes.toByteArray()
        }

        var rejected = false
        try {
            RideOfferInboxCodec.decode(legacy)
        } catch (_: IOException) {
            rejected = true
        }
        assertTrue("a version 2 inbox must not be read back", rejected)
    }

    @Test
    fun retentionKeepsTheLastThirtyOffers() {
        val now = 1_000_000_000L
        val events = (1..40).map { index ->
            offer(pickup = null, destination = null, receivedAt = now - (40 - index) * 1_000L)
        }

        val kept = RideOfferRetentionPolicy.retain(events, now)

        assertEquals(RideOfferRetentionPolicy.MAX_EVENTS, kept.size)
        assertEquals(now, kept.last().receivedAtEpochMillis)
        assertEquals(now - 29_000L, kept.first().receivedAtEpochMillis)
    }

    @Test
    fun retentionDropsAnythingOlderThanADayAndKeepsAClockSkewedOffer() {
        val now = 1_000_000_000L
        val events = listOf(
            offer(pickup = null, destination = null, receivedAt = now - RideOfferRetentionPolicy.MAX_AGE_MILLIS - 1L),
            offer(pickup = null, destination = null, receivedAt = now - 60_000L),
            offer(pickup = null, destination = null, receivedAt = now + 5_000L),
        )

        val kept = RideOfferRetentionPolicy.retain(events, now)

        assertEquals(2, kept.size)
        assertTrue(kept.none { it.receivedAtEpochMillis < now - RideOfferRetentionPolicy.MAX_AGE_MILLIS })
        assertEquals(now + 5_000L, kept.last().receivedAtEpochMillis)
    }

    private fun sha256(text: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

    private fun offer(
        pickup: String?,
        destination: String?,
        receivedAt: Long = 1_000L,
        commissionPercentOnScreen: Double? = null,
        fareIncludesServiceFees: Boolean = false,
        bidOptionsEgp: List<Double> = emptyList(),
    ) = RideOfferEvent(
        id = "screen-test",
        provider = RideProvider.DIDI,
        sourcePackage = RideProvider.DIDI.packageName,
        receivedAtEpochMillis = receivedAt,
        fareAmount = 76.2,
        currency = "EGP",
        distanceKm = 4.6,
        distanceMeaning = RideDistanceMeaning.TRIP,
        pickup = pickup,
        destination = destination,
        parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
        system = RideProviderSystem.WASALNY,
        pickupEtaMinutes = 3.0,
        pickupDistanceKm = 0.24,
        tripDurationMinutes = 13.0,
        tripDistanceKm = 4.6,
        commissionPercentOnScreen = commissionPercentOnScreen,
        fareIncludesServiceFees = fareIncludesServiceFees,
        bidOptionsEgp = bidOptionsEgp,
    )
}
