package com.mosaabai.fleetcommander.economics

import com.mosaabai.fleetcommander.testing.PropertyCases
import com.mosaabai.fleetcommander.testing.doubleIn
import com.mosaabai.fleetcommander.testing.pick
import java.math.BigDecimal
import java.math.MathContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Property (contract) tests for the single money kernel, [UnifiedRideEconomicsEngine].
 *
 * The example-based tests in [UnifiedRideEconomicsEngineTest] pin hand-picked numbers. These
 * tests state the rules the kernel must obey for *every* input and check them on thousands of
 * seeded random inputs (see [PropertyCases]) plus exhaustive range corners:
 *
 *  - accounting identities (fare = fee + payout, net = payout - operating costs, ...),
 *  - agreement with an independent exact-decimal oracle,
 *  - direction of every input (a cost can never raise net, fare can never lower it),
 *  - fail-closed behaviour: missing -> NEEDS_DATA, illegal -> INVALID_INPUT, never a number,
 *  - every legal corner of the input space gives finite numbers.
 */
class UnifiedRideEconomicsPropertyTest {

    // ---------------------------------------------------------------- field table

    private class Field(
        val name: String,
        /** Documented inclusive limits. For trip distance the lower limit is exclusive zero. */
        val lowestValid: Double,
        val highestValid: Double,
        val realisticMin: Double,
        val realisticMax: Double,
        val illegal: List<Double>,
        val isLegal: (Double) -> Boolean,
        val get: (UnifiedRideEconomicsInput) -> Double?,
        val set: (UnifiedRideEconomicsInput, Double?) -> UnifiedRideEconomicsInput,
    )

    private val nonFinite = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)

    private val feeField = Field(
        name = "platformFeePercent",
        lowestValid = 0.0, highestValid = 100.0, realisticMin = 0.0, realisticMax = 30.0,
        illegal = listOf(-0.01, 100.0.nextUp(), 101.0, 250.0) + nonFinite,
        isLegal = { it.isFinite() && it in 0.0..100.0 },
        get = { it.platformFeePercent },
        set = { input, value -> input.copy(platformFeePercent = value) },
    )

    /** Every numeric input except platformFeePercent (only meaningful for the GROSS basis). */
    private val baseFields = listOf(
        Field(
            name = "fareEgp",
            lowestValid = 0.01, highestValid = 1_000_000.0, realisticMin = 5.0, realisticMax = 800.0,
            illegal = listOf(0.0, -1.0, 0.01.nextDown(), 1_000_000.0.nextUp(), 1.0e12) + nonFinite,
            isLegal = { it.isFinite() && it in 0.01..1_000_000.0 },
            get = { it.fareEgp },
            set = { input, value -> input.copy(fareEgp = value) },
        ),
        Field(
            name = "pickupDistanceKm",
            lowestValid = 0.0, highestValid = 10_000.0, realisticMin = 0.0, realisticMax = 15.0,
            illegal = listOf(-0.001, -5.0, 10_000.0.nextUp(), 1.0e9) + nonFinite,
            isLegal = { it.isFinite() && it in 0.0..10_000.0 },
            get = { it.pickupDistanceKm },
            set = { input, value -> input.copy(pickupDistanceKm = value) },
        ),
        Field(
            name = "tripDistanceKm",
            lowestValid = 0.001, highestValid = 10_000.0, realisticMin = 0.5, realisticMax = 60.0,
            illegal = listOf(0.0, -0.001, -5.0, 10_000.0.nextUp(), 1.0e9) + nonFinite,
            isLegal = { it.isFinite() && it > 0.0 && it <= 10_000.0 },
            get = { it.tripDistanceKm },
            set = { input, value -> input.copy(tripDistanceKm = value) },
        ),
        Field(
            name = "emptyReturnDistanceKm",
            lowestValid = 0.0, highestValid = 10_000.0, realisticMin = 0.0, realisticMax = 40.0,
            illegal = listOf(-0.001, -5.0, 10_000.0.nextUp(), 1.0e9) + nonFinite,
            isLegal = { it.isFinite() && it in 0.0..10_000.0 },
            get = { it.emptyReturnDistanceKm },
            set = { input, value -> input.copy(emptyReturnDistanceKm = value) },
        ),
        Field(
            name = "durationMinutes",
            lowestValid = 0.1, highestValid = 10_080.0, realisticMin = 3.0, realisticMax = 180.0,
            illegal = listOf(0.0, -1.0, 0.1.nextDown(), 10_080.0.nextUp(), 1.0e7) + nonFinite,
            isLegal = { it.isFinite() && it in 0.1..10_080.0 },
            get = { it.durationMinutes },
            set = { input, value -> input.copy(durationMinutes = value) },
        ),
        Field(
            name = "fuelConsumptionLitersPer100Km",
            lowestValid = 1.0, highestValid = 50.0, realisticMin = 4.0, realisticMax = 20.0,
            illegal = listOf(0.0, -3.0, 1.0.nextDown(), 50.0.nextUp(), 500.0) + nonFinite,
            isLegal = { it.isFinite() && it in 1.0..50.0 },
            get = { it.fuelConsumptionLitersPer100Km },
            set = { input, value -> input.copy(fuelConsumptionLitersPer100Km = value) },
        ),
        Field(
            name = "fuelPriceEgpPerLiter",
            lowestValid = 0.01, highestValid = 10_000.0, realisticMin = 5.0, realisticMax = 60.0,
            illegal = listOf(0.0, -1.0, 0.01.nextDown(), 10_000.0.nextUp(), 1.0e9) + nonFinite,
            isLegal = { it.isFinite() && it in 0.01..10_000.0 },
            get = { it.fuelPriceEgpPerLiter },
            set = { input, value -> input.copy(fuelPriceEgpPerLiter = value) },
        ),
        Field(
            name = "maintenanceCostEgpPerKm",
            lowestValid = 0.0, highestValid = 1_000.0, realisticMin = 0.0, realisticMax = 5.0,
            illegal = listOf(-0.001, -2.0, 1_000.0.nextUp(), 1.0e6) + nonFinite,
            isLegal = { it.isFinite() && it in 0.0..1_000.0 },
            get = { it.maintenanceCostEgpPerKm },
            set = { input, value -> input.copy(maintenanceCostEgpPerKm = value) },
        ),
        Field(
            name = "otherCostsEgp",
            lowestValid = 0.0, highestValid = 1_000_000.0, realisticMin = 0.0, realisticMax = 100.0,
            illegal = listOf(-0.01, -50.0, 1_000_000.0.nextUp(), 1.0e12) + nonFinite,
            isLegal = { it.isFinite() && it in 0.0..1_000_000.0 },
            get = { it.otherCostsEgp },
            set = { input, value -> input.copy(otherCostsEgp = value) },
        ),
    )

    private fun fieldsFor(basis: RideOfferFareBasis?): List<Field> =
        if (basis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) baseFields + feeField else baseFields

    private fun fieldNamed(name: String): Field = (baseFields + feeField).first { it.name == name }

    // ---------------------------------------------------------------- generators

    private fun skeleton(basis: RideOfferFareBasis?) = UnifiedRideEconomicsInput(
        fareEgp = null, fareBasis = basis, platformFeePercent = null,
        pickupDistanceKm = null, tripDistanceKm = null, emptyReturnDistanceKm = null,
        durationMinutes = null, fuelConsumptionLitersPer100Km = null, fuelPriceEgpPerLiter = null,
        maintenanceCostEgpPerKm = null, otherCostsEgp = null,
    )

    /** A legal draw over the whole documented range; 1 in 8 draws sits exactly on an edge. */
    private fun drawLegal(random: Random, field: Field): Double = when (random.nextInt(16)) {
        0 -> field.lowestValid
        1 -> field.highestValid
        else -> random.doubleIn(field.lowestValid, field.highestValid)
    }

    /**
     * A fully populated legal input. Realistic mode uses Cairo-sized values (so net is often
     * positive and often negative); otherwise the whole legal range, edges included, is used.
     */
    private fun validInput(
        random: Random,
        basis: RideOfferFareBasis = if (random.nextBoolean()) {
            RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
        } else {
            RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
        },
        realistic: Boolean = random.nextInt(5) != 0,
    ): UnifiedRideEconomicsInput {
        var input = skeleton(basis)
        for (field in baseFields + feeField) {
            val value = if (realistic) {
                random.doubleIn(field.realisticMin, field.realisticMax)
            } else {
                drawLegal(random, field)
            }
            input = field.set(input, value)
        }
        if (basis != RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE && random.nextBoolean()) {
            // The fee is irrelevant for a driver-payout fare, so callers may legitimately omit it.
            input = feeField.set(input, null)
        }
        return input
    }

    // ---------------------------------------------------------------- oracle and helpers

    /** Independent exact-decimal evaluation of the documented formulas. */
    private class Oracle(
        val fee: BigDecimal,
        val payout: BigDecimal,
        val fuel: BigDecimal,
        val maintenance: BigDecimal,
        val operating: BigDecimal,
        val net: BigDecimal,
        val totalKm: BigDecimal,
        val perHour: BigDecimal,
        val perKm: BigDecimal,
    )

    private fun oracle(input: UnifiedRideEconomicsInput): Oracle {
        val mc = MathContext(60)
        fun d(value: Double?) = BigDecimal(requireNotNull(value))
        val hundred = BigDecimal(100)
        val fare = d(input.fareEgp)
        val feePercent = if (input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
            d(input.platformFeePercent)
        } else {
            BigDecimal.ZERO
        }
        val totalKm = d(input.pickupDistanceKm).add(d(input.tripDistanceKm)).add(d(input.emptyReturnDistanceKm))
        val fee = fare.multiply(feePercent).divide(hundred, mc)
        val payout = fare.subtract(fee)
        val litres = totalKm.multiply(d(input.fuelConsumptionLitersPer100Km)).divide(hundred, mc)
        val fuel = litres.multiply(d(input.fuelPriceEgpPerLiter))
        val maintenance = totalKm.multiply(d(input.maintenanceCostEgpPerKm))
        val operating = fuel.add(maintenance).add(d(input.otherCostsEgp))
        val net = payout.subtract(operating)
        val hours = d(input.durationMinutes).divide(BigDecimal(60), mc)
        return Oracle(
            fee, payout, fuel, maintenance, operating, net, totalKm,
            perHour = net.divide(hours, mc),
            perKm = net.divide(totalKm, mc),
        )
    }

    private fun near(label: String, expected: Double, actual: Double?, tolerance: Double) {
        assertNotNull("$label is null", actual)
        assertTrue(
            "$label: expected $expected but was $actual (tolerance $tolerance)",
            abs(expected - actual!!) <= tolerance,
        )
    }

    private fun near(label: String, expected: BigDecimal, actual: Double?, tolerance: Double) =
        near(label, expected.toDouble(), actual, tolerance)

    private fun assertNoNumbers(label: String, a: UnifiedRideEconomicsAssessment) {
        val numbers = listOf(
            a.grossFareEgp, a.driverPayoutEgp, a.platformFeeEgp, a.fuelCostEgp, a.maintenanceCostEgp,
            a.otherCostsEgp, a.operatingCostsEgp, a.totalDeductionEgp, a.totalDistanceKm, a.netEgp,
            a.netPerHourEgp, a.netPerKmEgp,
        )
        assertTrue("$label: a non-READY result leaked numbers: $a", numbers.all { it == null })
    }

    private fun assertReady(label: String, a: UnifiedRideEconomicsAssessment): UnifiedRideEconomicsAssessment {
        assertEquals("$label: $a", UnifiedEconomicsStatus.READY, a.status)
        assertTrue("$label: missingInputs must be empty", a.missingInputs.isEmpty())
        assertTrue("$label: validationErrors must be empty", a.validationErrors.isEmpty())
        val numbers = listOf(
            a.driverPayoutEgp, a.platformFeeEgp, a.fuelCostEgp, a.maintenanceCostEgp, a.otherCostsEgp,
            a.operatingCostsEgp, a.totalDeductionEgp, a.totalDistanceKm, a.netEgp, a.netPerHourEgp,
            a.netPerKmEgp,
        )
        assertTrue("$label: READY must carry every number", numbers.all { it != null })
        assertTrue("$label: READY numbers must be finite: $a", numbers.all { it!!.isFinite() })
        return a
    }

    /** Rounding noise of a double computation scales with the size of what was added/subtracted. */
    private fun netTolerance(a: UnifiedRideEconomicsAssessment): Double =
        1e-9 * (abs(a.driverPayoutEgp!!) + abs(a.operatingCostsEgp!!)) + 1e-9

    /** Raises [field] by a visible relative step, staying inside the legal range; null if it cannot move. */
    private fun raised(random: Random, field: Field, old: Double): Double? {
        val step = (abs(old) * 0.05 + 0.1) * random.doubleIn(0.1, 1.0)
        val candidate = min(field.highestValid, old + step)
        return candidate.takeIf { it > old }
    }

    // ---------------------------------------------------------------- properties

    @Test
    fun readyResultsObeyEveryAccountingIdentityAndMatchAnExactDecimalOracle() {
        PropertyCases.forAll("accounting identities + oracle", seed = 11) { random, _ ->
            val input = validInput(random)
            val a = assertReady("input=$input", UnifiedRideEconomicsEngine.evaluate(input))
            val o = oracle(input)
            val fare = input.fareEgp!!
            val gross = input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
            val payout = a.driverPayoutEgp!!
            val fee = a.platformFeeEgp!!
            val operating = a.operatingCostsEgp!!
            val net = a.netEgp!!
            val totalKm = a.totalDistanceKm!!
            val tol = netTolerance(a)

            // Identities that must hold regardless of how the formulas are written.
            near("fare = fee + payout", fare, payout + fee, 1e-9 * (fare + 1.0))
            near("operating = fuel + maintenance + other", operating, a.fuelCostEgp!! + a.maintenanceCostEgp!! + a.otherCostsEgp!!, tol)
            near("total deductions = fee + operating", a.totalDeductionEgp!!, fee + operating, tol)
            near("net = payout - operating", net, payout - operating, tol)
            near("net = fare - total deductions", net, fare - a.totalDeductionEgp!!, tol)
            near("total km = sum of legs", totalKm, input.pickupDistanceKm!! + input.tripDistanceKm!! + input.emptyReturnDistanceKm!!, 1e-9 * (totalKm + 1.0))
            near("net per km x km = net", net, a.netPerKmEgp!! * totalKm, tol + 1e-9 * abs(net))
            near("net per hour x hours = net", net, a.netPerHourEgp!! * (input.durationMinutes!! / 60.0), tol + 1e-9 * abs(net))
            assertEquals("other costs pass through unchanged", input.otherCostsEgp!!, a.otherCostsEgp!!, 0.0)
            assertTrue("fee cannot be negative or exceed the fare: $fee vs $fare", fee >= -1e-9 * fare && fee <= fare * (1.0 + 1e-9))
            if (gross) {
                assertEquals("gross fare is reported for the GROSS basis", fare, a.grossFareEgp!!, 0.0)
            } else {
                assertNull("no gross fare is reported for a driver-payout fare", a.grossFareEgp)
            }

            // The same numbers recomputed independently in exact decimal arithmetic.
            near("fee", o.fee, fee, 1e-9 * (fare + 1.0))
            near("payout", o.payout, payout, 1e-9 * (fare + 1.0))
            near("fuel cost", o.fuel, a.fuelCostEgp, 1e-9 * (o.fuel.toDouble() + 1.0))
            near("maintenance cost", o.maintenance, a.maintenanceCostEgp, 1e-9 * (o.maintenance.toDouble() + 1.0))
            near("operating costs", o.operating, operating, 1e-9 * (o.operating.toDouble() + 1.0))
            near("net", o.net, net, tol)
            near("total km", o.totalKm, totalKm, 1e-9 * (totalKm + 1.0))
            near("net per hour", o.perHour, a.netPerHourEgp, tol / (input.durationMinutes!! / 60.0) + 1e-9 * abs(o.perHour.toDouble()))
            near("net per km", o.perKm, a.netPerKmEgp, tol / totalKm + 1e-9 * abs(o.perKm.toDouble()))
        }
    }

    @Test
    fun driverPayoutFaresIgnorePlatformFeePercentCompletely() {
        PropertyCases.forAll("payout basis ignores fee", seed = 12) { random, _ ->
            val base = validInput(random, basis = RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE)
            val reference = assertReady("input=$base", UnifiedRideEconomicsEngine.evaluate(feeField.set(base, null)))
            assertEquals("fee is zero", 0.0, reference.platformFeeEgp!!, 0.0)
            assertEquals("payout is the fare", base.fareEgp!!, reference.driverPayoutEgp!!, 0.0)
            assertNull(reference.grossFareEgp)

            val noise = listOf(null, 0.0, 12.5, 100.0, 250.0, -40.0, Double.NaN, Double.POSITIVE_INFINITY)
            for (fee in noise) {
                assertEquals(
                    "platformFeePercent=$fee must not change a driver-payout result",
                    reference,
                    UnifiedRideEconomicsEngine.evaluate(feeField.set(base, fee)),
                )
            }
        }
    }

    @Test
    fun grossFareFeeEndpointsAreExact() {
        PropertyCases.forAll("gross fee endpoints", seed = 13) { random, _ ->
            val base = validInput(random, basis = RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE)
            val fare = base.fareEgp!!

            val free = assertReady("0% fee", UnifiedRideEconomicsEngine.evaluate(feeField.set(base, 0.0)))
            assertEquals("0% fee keeps the whole fare", fare, free.driverPayoutEgp!!, 0.0)
            assertEquals(0.0, free.platformFeeEgp!!, 0.0)
            assertEquals(fare, free.grossFareEgp!!, 0.0)

            val all = assertReady("100% fee", UnifiedRideEconomicsEngine.evaluate(feeField.set(base, 100.0)))
            near("100% fee leaves no payout", 0.0, all.driverPayoutEgp, 1e-9 * (fare + 1.0))
            assertTrue("with no payout the ride cannot be profitable: ${all.netEgp}", all.netEgp!! < 0.0)
        }
    }

    @Test
    fun netIsLinearInTheMoneyInputs() {
        PropertyCases.forAll("linearity", seed = 14) { random, _ ->
            val input = validInput(random, realistic = true)
            val before = assertReady("input=$input", UnifiedRideEconomicsEngine.evaluate(input))

            val extraCost = random.doubleIn(0.5, 500.0)
            val costlier = assertReady(
                "other +$extraCost",
                UnifiedRideEconomicsEngine.evaluate(fieldNamed("otherCostsEgp").set(input, input.otherCostsEgp!! + extraCost)),
            )
            near("net drops by exactly the extra cost", before.netEgp!! - extraCost, costlier.netEgp, netTolerance(before) + 1e-9 * extraCost)
            near("fee unaffected by costs", before.platformFeeEgp!!, costlier.platformFeeEgp, 1e-12)

            val extraFare = random.doubleIn(1.0, 500.0)
            val richer = assertReady(
                "fare +$extraFare",
                UnifiedRideEconomicsEngine.evaluate(fieldNamed("fareEgp").set(input, input.fareEgp!! + extraFare)),
            )
            val kept = if (input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
                extraFare * (1.0 - input.platformFeePercent!! / 100.0)
            } else {
                extraFare
            }
            near("net rises by the part of the extra fare the driver keeps", before.netEgp!! + kept, richer.netEgp, netTolerance(richer) + 1e-9 * extraFare)
        }
    }

    @Test
    fun worseningAnyCostNeverRaisesNetAndAHigherFareNeverLowersIt() {
        PropertyCases.forAll("direction of every input", seed = 15) { random, _ ->
            val input = validInput(random)
            val before = assertReady("input=$input", UnifiedRideEconomicsEngine.evaluate(input))
            val costFields = fieldsFor(input.fareBasis).filter { it.name != "fareEgp" && it.name != "durationMinutes" }

            for (field in costFields) {
                val old = field.get(input)!!
                val worse = raised(random, field, old) ?: continue
                val after = assertReady("${field.name} $old -> $worse", UnifiedRideEconomicsEngine.evaluate(field.set(input, worse)))
                assertTrue(
                    "raising ${field.name} from $old to $worse must not raise net (${before.netEgp} -> ${after.netEgp}); input=$input",
                    after.netEgp!! <= before.netEgp!! + netTolerance(before),
                )
            }

            val fareField = fieldNamed("fareEgp")
            val betterFare = raised(random, fareField, input.fareEgp!!)
            if (betterFare != null) {
                val after = assertReady("fare -> $betterFare", UnifiedRideEconomicsEngine.evaluate(fareField.set(input, betterFare)))
                assertTrue(
                    "raising the fare must not lower net (${before.netEgp} -> ${after.netEgp}); input=$input",
                    after.netEgp!! >= before.netEgp!! - netTolerance(before),
                )
            }
        }
    }

    @Test
    fun durationOnlyScalesTheHourlyRate() {
        PropertyCases.forAll("duration", seed = 16) { random, _ ->
            val input = validInput(random)
            val durationField = fieldNamed("durationMinutes")
            val first = assertReady("input=$input", UnifiedRideEconomicsEngine.evaluate(input))
            val otherMinutes = random.doubleIn(durationField.lowestValid, durationField.highestValid)
            val second = assertReady("minutes=$otherMinutes", UnifiedRideEconomicsEngine.evaluate(durationField.set(input, otherMinutes)))

            assertEquals("net must not depend on duration", first.netEgp!!, second.netEgp!!, 0.0)
            assertEquals("net per km must not depend on duration", first.netPerKmEgp!!, second.netPerKmEgp!!, 0.0)
            assertEquals("total deductions must not depend on duration", first.totalDeductionEgp!!, second.totalDeductionEgp!!, 0.0)
            val scale = abs(first.netEgp!!) + 1.0
            near(
                "hourly rate x hours is constant",
                first.netPerHourEgp!! * (input.durationMinutes!! / 60.0),
                second.netPerHourEgp!! * (otherMinutes / 60.0),
                1e-9 * scale,
            )
        }
    }

    @Test
    fun scalingEveryMoneyInputByTheSameFactorScalesEveryMoneyOutput() {
        PropertyCases.forAll("currency homogeneity", seed = 17) { random, _ ->
            val input = validInput(random, realistic = true)
            val k = random.doubleIn(0.25, 4.0)
            val scaled = input.copy(
                fareEgp = input.fareEgp!! * k,
                fuelPriceEgpPerLiter = input.fuelPriceEgpPerLiter!! * k,
                maintenanceCostEgpPerKm = input.maintenanceCostEgpPerKm!! * k,
                otherCostsEgp = input.otherCostsEgp!! * k,
            )
            val a = assertReady("input=$input", UnifiedRideEconomicsEngine.evaluate(input))
            val b = assertReady("k=$k", UnifiedRideEconomicsEngine.evaluate(scaled))
            val tol = (netTolerance(a) + netTolerance(b)) * max(1.0, k)

            near("net scales", a.netEgp!! * k, b.netEgp, tol)
            near("net per hour scales", a.netPerHourEgp!! * k, b.netPerHourEgp, tol / (input.durationMinutes!! / 60.0) + 1e-9)
            near("net per km scales", a.netPerKmEgp!! * k, b.netPerKmEgp, tol / a.totalDistanceKm!! + 1e-9)
            near("operating costs scale", a.operatingCostsEgp!! * k, b.operatingCostsEgp, tol)
            near("fee scales", a.platformFeeEgp!! * k, b.platformFeeEgp, tol)
            assertEquals("distance is not money and must not change", a.totalDistanceKm!!, b.totalDistanceKm!!, 0.0)
        }
    }

    @Test
    fun missingInputsAreNamedExactlyAndNeverProduceNumbers() {
        PropertyCases.forAll("missing inputs", seed = 18) { random, _ ->
            var input = validInput(random, realistic = true)
            val nulled = linkedSetOf<String>()
            for (field in baseFields + feeField) {
                if (random.nextInt(5) == 0) {
                    input = field.set(input, null)
                    nulled += field.name
                }
            }
            if (random.nextInt(8) == 0) {
                input = input.copy(fareBasis = null)
                nulled += "fareBasis"
            }
            // The fee is only required when the fare is explicitly a GROSS fare.
            if (input.fareBasis != RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) nulled -= "platformFeePercent"

            val a = UnifiedRideEconomicsEngine.evaluate(input)
            if (nulled.isEmpty()) {
                assertReady("nothing missing: $input", a)
            } else {
                assertEquals("input=$input", UnifiedEconomicsStatus.NEEDS_DATA, a.status)
                assertEquals("missing names for $input", nulled, a.missingInputs.toSet())
                assertEquals("no duplicate names", a.missingInputs.size, a.missingInputs.toSet().size)
                assertTrue(a.validationErrors.isEmpty())
                assertNoNumbers("NEEDS_DATA", a)
            }
        }
    }

    @Test
    fun everyIllegalValueIsRejectedByNameAndNeverProducesNumbers() {
        PropertyCases.forAll("illegal values", seed = 19, cases = 300) { random, _ ->
            val input = validInput(random, realistic = true)
            for (field in fieldsFor(input.fareBasis)) {
                for (bad in field.illegal) {
                    val a = UnifiedRideEconomicsEngine.evaluate(field.set(input, bad))
                    assertEquals("${field.name}=$bad must be INVALID_INPUT; result=$a", UnifiedEconomicsStatus.INVALID_INPUT, a.status)
                    assertTrue("${field.name}=$bad: no missing inputs expected", a.missingInputs.isEmpty())
                    assertEquals("${field.name}=$bad should report exactly one error: ${a.validationErrors}", 1, a.validationErrors.size)
                    assertTrue("error must name ${field.name}: ${a.validationErrors}", a.validationErrors.single().startsWith(field.name))
                    assertNoNumbers("${field.name}=$bad", a)
                }
            }
        }
    }

    @Test
    fun documentedLimitsAreInclusiveAndTheNextRepresentableValueOutsideIsRejected() {
        PropertyCases.forAll("limits", seed = 20, cases = 300) { random, _ ->
            val input = validInput(random, realistic = true)
            for (field in fieldsFor(input.fareBasis)) {
                for (edge in listOf(field.lowestValid, field.highestValid)) {
                    val a = UnifiedRideEconomicsEngine.evaluate(field.set(input, edge))
                    assertReady("${field.name} at its limit $edge", a)
                    assertTrue("${field.name} limit $edge must be legal", field.isLegal(edge))
                }
            }
        }
        // Exact edges of the exclusive-zero trip distance.
        val trip = fieldNamed("tripDistanceKm")
        val base = validInput(PropertyCases.caseRandom(20, 0), realistic = true)
        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, UnifiedRideEconomicsEngine.evaluate(trip.set(base, 0.0)).status)
        assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, UnifiedRideEconomicsEngine.evaluate(trip.set(base, -0.0)).status)
        assertEquals(UnifiedEconomicsStatus.READY, UnifiedRideEconomicsEngine.evaluate(trip.set(base, 1e-3)).status)
    }

    @Test
    fun everyCornerOfTheLegalInputSpaceIsReadyAndFinite() {
        var corners = 0
        for (basis in RideOfferFareBasis.values()) {
            val fields = fieldsFor(basis)
            for (mask in 0 until (1 shl fields.size)) {
                var input = skeleton(basis)
                fields.forEachIndexed { index, field ->
                    val high = ((mask shr index) and 1) == 1
                    input = field.set(input, if (high) field.highestValid else field.lowestValid)
                }
                assertReady("corner mask=$mask basis=$basis input=$input", UnifiedRideEconomicsEngine.evaluate(input))
                corners++
            }
        }
        assertEquals("1024 GROSS corners + 512 payout corners", 1024 + 512, corners)
    }

    @Test
    fun arbitraryInputsNeverCrashAndOnlyReadyResultsCarryNumbers() {
        val statuses = mutableMapOf<UnifiedEconomicsStatus, Int>()
        PropertyCases.forAll("garbage in, fail closed out", seed = 21) { random, _ ->
            val basis = when (random.nextInt(10)) {
                0 -> null
                in 1..5 -> RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
                else -> RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
            }
            var input = skeleton(basis)
            val expectedMissing = linkedSetOf<String>()
            val expectedInvalid = linkedSetOf<String>()
            if (basis == null) expectedMissing += "fareBasis"
            for (field in baseFields + feeField) {
                val applicable = field !== feeField || basis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
                val value: Double? = when (random.nextInt(10)) {
                    0 -> null
                    1 -> random.pick(field.illegal)
                    else -> drawLegal(random, field)
                }
                input = field.set(input, value)
                if (!applicable) continue
                if (value == null) expectedMissing += field.name else if (!field.isLegal(value)) expectedInvalid += field.name
            }

            val a = UnifiedRideEconomicsEngine.evaluate(input)
            statuses.merge(a.status, 1, Int::plus)
            when {
                expectedMissing.isNotEmpty() -> {
                    assertEquals("input=$input", UnifiedEconomicsStatus.NEEDS_DATA, a.status)
                    assertEquals(expectedMissing, a.missingInputs.toSet())
                }
                expectedInvalid.isNotEmpty() -> {
                    assertEquals("input=$input", UnifiedEconomicsStatus.INVALID_INPUT, a.status)
                    assertEquals(expectedInvalid.size, a.validationErrors.size)
                    for (name in expectedInvalid) {
                        assertTrue("$name must be reported: ${a.validationErrors}", a.validationErrors.any { it.startsWith(name) })
                    }
                }
                else -> assertReady("fully legal input=$input", a)
            }
            if (a.status != UnifiedEconomicsStatus.READY) assertNoNumbers("input=$input", a)
        }
        // The generator must exercise all three outcomes, or the property above proves little.
        for (status in UnifiedEconomicsStatus.values()) {
            assertTrue("generator never produced $status: $statuses", (statuses[status] ?: 0) >= 100)
        }
    }

    @Test
    fun evaluationIsDeterministicAndDoesNotDependOnCallOrder() {
        PropertyCases.forAll("determinism", seed = 22) { random, _ ->
            val input = validInput(random)
            val first = UnifiedRideEconomicsEngine.evaluate(input)
            UnifiedRideEconomicsEngine.evaluate(validInput(random)) // an unrelated call in between
            assertEquals("input=$input", first, UnifiedRideEconomicsEngine.evaluate(input))
            assertEquals("input=$input", first, UnifiedRideEconomicsEngine.evaluate(input.copy()))
        }
    }

    @Test
    fun aSubnormalTripDistanceCannotSneakAnInfiniteRateThroughAsReady() {
        val input = fieldNamed("tripDistanceKm").set(validInput(PropertyCases.caseRandom(23, 0), realistic = true), Double.MIN_VALUE)
            .copy(pickupDistanceKm = 0.0, emptyReturnDistanceKm = 0.0)
        val a = UnifiedRideEconomicsEngine.evaluate(input)
        if (a.status == UnifiedEconomicsStatus.READY) {
            assertReady("subnormal trip", a)
        } else {
            assertEquals(UnifiedEconomicsStatus.INVALID_INPUT, a.status)
            assertNoNumbers("subnormal trip", a)
        }
    }

    @Test
    fun theGeneratorReallyExploresBothBasesAndBothSignsOfNet() {
        var gross = 0
        var payout = 0
        var profitable = 0
        var losing = 0
        PropertyCases.forAll("generator coverage", seed = 11) { random, _ ->
            val input = validInput(random)
            val a = UnifiedRideEconomicsEngine.evaluate(input)
            if (input.fareBasis == RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE) gross++ else payout++
            if (a.netEgp!! > 0.0) profitable++ else losing++
        }
        assertFalse("GROSS cases: $gross", gross < 500)
        assertFalse("payout cases: $payout", payout < 500)
        assertFalse("profitable cases: $profitable", profitable < 300)
        assertFalse("losing cases: $losing", losing < 300)
    }
}
