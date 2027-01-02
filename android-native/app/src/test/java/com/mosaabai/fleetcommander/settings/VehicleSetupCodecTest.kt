package com.mosaabai.fleetcommander.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleSetupCodecTest {
    @Test
    fun roundTripsEveryField() {
        val document = VehicleSetupDocument(
            setup = VehicleSetup(
                fuelMode = FuelMode.BOTH,
                gasPriceEgpPerCubicMeter = 15.5,
                gasKmPerCubicMeter = 11.0,
                petrolPriceEgpPerLitre = 24.5,
                petrolKmPerLitre = 14.0,
                gasSharePercent = 80.0,
                idlePetrolEgpPerShift = 20.0,
                netTargetEgpPerShift = 1000.0,
                rentEgpPerShift = 500.0,
                shiftHours = 8.0,
                allowedKmPerShift = 200.0,
            ),
            savedAtEpochMillis = 1_767_000_000_000L,
        )
        assertEquals(document, VehicleSetupCodec.decode(VehicleSetupCodec.encode(document)))
    }

    @Test
    fun absentKeysDecodeAsNotEnteredInsteadOfDefaults() {
        val decoded = VehicleSetupCodec.decode("FCVS1\nfuelMode=GAS\nnetTargetEgpPerShift=1200.0\n")
        val setup = requireNotNull(decoded).setup
        assertNull(setup.gasPriceEgpPerCubicMeter)
        assertNull(setup.gasKmPerCubicMeter)
        assertNull(setup.allowedKmPerShift)
        assertEquals(1200.0, setup.netTargetEgpPerShift!!, 1e-9)
        assertEquals(FuelMode.GAS, setup.fuelMode)
        assertNull(decoded.savedAtEpochMillis)
    }

    @Test
    fun unknownKeysAreIgnoredSoANewerFileStaysReadable() {
        val decoded = VehicleSetupCodec.decode(
            "FCVS1\nfuelMode=PETROL\npetrolKmPerLitre=14.0\nfutureKey=42\n",
        )
        assertEquals(FuelMode.PETROL, requireNotNull(decoded).setup.fuelMode)
        assertEquals(14.0, decoded.setup.petrolKmPerLitre!!, 1e-9)
    }

    @Test
    fun foreignOrCorruptContentIsRejected() {
        assertNull(VehicleSetupCodec.decode(""))
        assertNull(VehicleSetupCodec.decode("FCOP1\nfuelMode=GAS\n"))
        assertNull(VehicleSetupCodec.decode("FCVS1\nfuelMode=DIESEL\n"))
        assertNull(VehicleSetupCodec.decode("FCVS1\nfuelMode=GAS\ngasPriceEgpPerCubicMeter=abc\n"))
        assertNull(VehicleSetupCodec.decode("FCVS1\nbrokenline\n"))
    }
}
