package com.mosaabai.fleetcommander.operations

import com.mosaabai.fleetcommander.shift.ShiftDecisionAssessment
import com.mosaabai.fleetcommander.shift.ShiftDecisionInput
import com.mosaabai.fleetcommander.shift.ShiftDecisionStatus
import com.mosaabai.fleetcommander.shift.ShiftFareBasis
import com.mosaabai.fleetcommander.shift.ShiftInputSource
import com.mosaabai.fleetcommander.shift.ShiftRecommendation
import com.mosaabai.fleetcommander.shift.SourcedValue
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class RideDecisionSnapshotCodecTest {
    private fun snapshot(id: String, capturedAt: Long = 1_000L, net: Double? = 120.0) =
        RideDecisionSnapshot.capture(
            offerId = id,
            provider = "UBER",
            capturedAtEpochMillis = capturedAt,
            input = ShiftDecisionInput(
                fareEgp = SourcedValue(200.0, ShiftInputSource.NOTIFICATION),
                fareBasis = SourcedValue(ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, ShiftInputSource.MANUAL_ENTRY),
                commissionPercent = SourcedValue(null, null),
                pickupDistanceKm = SourcedValue(3.0, ShiftInputSource.MANUAL_ENTRY),
                tripDistanceKm = SourcedValue(10.0, ShiftInputSource.MANUAL_ENTRY),
                emptyReturnDistanceKm = SourcedValue(2.0, ShiftInputSource.MANUAL_ENTRY),
                totalDurationMinutes = SourcedValue(40.0, ShiftInputSource.MANUAL_ENTRY),
                fuelConsumptionLitersPer100Km = SourcedValue(8.0, ShiftInputSource.VEHICLE_PROFILE),
                fuelPriceEgpPerLiter = SourcedValue(17.0, ShiftInputSource.VEHICLE_PROFILE),
                maintenanceCostEgpPerKm = SourcedValue(1.5, ShiftInputSource.VEHICLE_PROFILE),
                otherCostEgp = SourcedValue(5.0, ShiftInputSource.MANUAL_ENTRY),
                minimumNetPerHourEgp = SourcedValue(180.0, ShiftInputSource.VEHICLE_PROFILE),
                minimumNetPerKmEgp = SourcedValue(7.0, ShiftInputSource.VEHICLE_PROFILE),
            ),
            assessment = ShiftDecisionAssessment(
                status = if (net == null) ShiftDecisionStatus.NEEDS_DATA else ShiftDecisionStatus.READY,
                recommendation = if (net == null) ShiftRecommendation.NEEDS_DATA else ShiftRecommendation.ACCEPT,
                netEgp = net,
                totalDistanceKm = 15.0,
                netPerHourEgp = net?.times(1.5),
                netPerKmEgp = net?.div(15.0),
                provenance = mapOf(
                    "fareEgp" to ShiftInputSource.NOTIFICATION,
                    "tripDistanceKm" to ShiftInputSource.MANUAL_ENTRY,
                ),
            ),
        )

    @Test
    fun codecRoundTripPreservesSnapshotAndProvenance() {
        val expected = listOf(snapshot("offer-1"), snapshot("offer-2", capturedAt = 2_000L, net = null))
        assertEquals(expected, RideDecisionSnapshotCodec.decode(RideDecisionSnapshotCodec.encode(expected)))
    }

    @Test
    fun upsertIsIdempotentAndKeepsNewestSnapshotForAnOffer() {
        val original = snapshot("offer-1")
        val revised = snapshot("offer-1", capturedAt = 3_000L, net = 150.0)
        val once = RideDecisionSnapshotCodec.upsert(emptyList(), original)
        val twice = RideDecisionSnapshotCodec.upsert(once, revised)
        assertEquals(1, twice.size)
        assertEquals(3_000L, twice.single().capturedAtEpochMillis)
        assertEquals(150.0, twice.single().estimatedNetEgp!!, 0.0001)
    }

    @Test
    fun codecRejectsCorruptHeaderTrailingBytesAndNonFiniteValues() {
        val valid = RideDecisionSnapshotCodec.encode(listOf(snapshot("offer-1")))
        val corrupt = valid.copyOf().also { it[0] = 0 }
        assertThrows(IOException::class.java) {
            RideDecisionSnapshotCodec.decode(corrupt)
        }
        assertThrows(IOException::class.java) {
            RideDecisionSnapshotCodec.decode(valid + byteArrayOf(1))
        }
        val invalid = snapshot("offer-2").copy(estimatedNetEgp = Double.NaN)
        assertThrows(IllegalArgumentException::class.java) {
            RideDecisionSnapshotCodec.encode(listOf(invalid))
        }
    }

    @Test
    fun collectionIsBoundedAndDuplicateOfferIdsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            RideDecisionSnapshotCodec.encode(listOf(snapshot("same"), snapshot("same")))
        }
        val bounded = (0 until RideDecisionSnapshotCodec.MAX_SNAPSHOTS).map { snapshot("offer-$it", it.toLong()) }
        assertEquals(RideDecisionSnapshotCodec.MAX_SNAPSHOTS, RideDecisionSnapshotCodec.decode(RideDecisionSnapshotCodec.encode(bounded)).size)
        val overflow = bounded + snapshot("overflow", 999_999L)
        assertTrue(runCatching { RideDecisionSnapshotCodec.encode(overflow) }.isFailure)
    }
}
