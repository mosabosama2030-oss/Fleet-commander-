package com.mosaabai.fleetcommander.shift

import com.mosaabai.fleetcommander.economics.RideOfferFareBasis
import com.mosaabai.fleetcommander.economics.UnifiedEconomicsStatus
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsEngine
import com.mosaabai.fleetcommander.economics.UnifiedRideEconomicsInput
import com.mosaabai.fleetcommander.testing.PropertyCases
import com.mosaabai.fleetcommander.testing.doubleIn
import com.mosaabai.fleetcommander.testing.pick
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.nextDown
import kotlin.math.nextUp
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Property (contract) tests for [ShiftDecisionEngine], the accept / wait / skip decision.
 *
 * Contracts checked on thousands of seeded random inputs (see [PropertyCases]):
 *  - the numbers are exactly the money kernel's numbers (no second formula in the adapter),
 *  - the recommendation follows the documented rule and its floors are inclusive,
 *  - a loss-making ride is never accepted, whatever the floors,
 *  - a worse ride never gets a better recommendation than a better ride (fixed floors),
 *  - a value without a source, or a source without a value, is never trusted,
 *  - sources are provenance only: they never change a number or a recommendation,
 *  - any input at all (missing, unsourced, illegal) fails closed and never crashes.
 */
class ShiftDecisionEnginePropertyTest {

    private val engine = ShiftDecisionEngine()

    // ---------------------------------------------------------------- field table

    private class SField(
        val name: String,
        val lowestValid: Double,
        /** Lowest value the economics kernel also accepts (trip distance must be > 0 there). */
        val readyMin: Double,
        val highestValid: Double,
        val realisticMin: Double,
        val realisticMax: Double,
        val illegal: List<Double>,
        val isLegal: (Double) -> Boolean,
        val get: (ShiftDecisionInput) -> SourcedValue<Double>,
        val set: (ShiftDecisionInput, SourcedValue<Double>) -> ShiftDecisionInput,
    )

    private val nonFinite = listOf(Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)

    private fun field(
        name: String,
        low: Double,
        high: Double,
        realistic: ClosedFloatingPointRange<Double>,
        illegal: List<Double>,
        readyMin: Double = low,
        get: (ShiftDecisionInput) -> SourcedValue<Double>,
        set: (ShiftDecisionInput, SourcedValue<Double>) -> ShiftDecisionInput,
    ) = SField(
        name, low, readyMin, high, realistic.start, realistic.endInclusive, illegal + nonFinite,
        { it.isFinite() && it in low..high }, get, set,
    )

    private val fare = field("fareEgp", 0.01, 1_000_000.0, 5.0..800.0, listOf(0.0, -1.0, 0.01.nextDown(), 1_000_000.0.nextUp()),
        get = { it.fareEgp }, set = { i, v -> i.copy(fareEgp = v) })
    private val pickup = field("pickupDistanceKm", 0.0, 10_000.0, 0.0..15.0, listOf(-0.001, 10_000.0.nextUp(), 1e9),
        get = { it.pickupDistanceKm }, set = { i, v -> i.copy(pickupDistanceKm = v) })
    private val trip = field("tripDistanceKm", 0.0, 10_000.0, 0.5..60.0, listOf(-0.001, 10_000.0.nextUp(), 1e9), readyMin = 0.001,
        get = { it.tripDistanceKm }, set = { i, v -> i.copy(tripDistanceKm = v) })
    private val emptyReturn = field("emptyReturnDistanceKm", 0.0, 10_000.0, 0.0..40.0, listOf(-0.001, 10_000.0.nextUp(), 1e9),
        get = { it.emptyReturnDistanceKm }, set = { i, v -> i.copy(emptyReturnDistanceKm = v) })
    private val duration = field("totalDurationMinutes", 0.1, 10_080.0, 3.0..180.0, listOf(0.0, -1.0, 0.1.nextDown(), 10_080.0.nextUp()),
        get = { it.totalDurationMinutes }, set = { i, v -> i.copy(totalDurationMinutes = v) })
    private val consumption = field("fuelConsumptionLitersPer100Km", 1.0, 50.0, 4.0..20.0, listOf(0.0, -3.0, 1.0.nextDown(), 50.0.nextUp()),
        get = { it.fuelConsumptionLitersPer100Km }, set = { i, v -> i.copy(fuelConsumptionLitersPer100Km = v) })
    private val fuelPrice = field("fuelPriceEgpPerLiter", 0.01, 10_000.0, 5.0..60.0, listOf(0.0, -1.0, 0.01.nextDown(), 10_000.0.nextUp()),
        get = { it.fuelPriceEgpPerLiter }, set = { i, v -> i.copy(fuelPriceEgpPerLiter = v) })
    private val maintenance = field("maintenanceCostEgpPerKm", 0.0, 1_000.0, 0.0..5.0, listOf(-0.001, 1_000.0.nextUp()),
        get = { it.maintenanceCostEgpPerKm }, set = { i, v -> i.copy(maintenanceCostEgpPerKm = v) })
    private val otherCost = field("otherCostEgp", 0.0, 1_000_000.0, 0.0..100.0, listOf(-0.01, 1_000_000.0.nextUp()),
        get = { it.otherCostEgp }, set = { i, v -> i.copy(otherCostEgp = v) })
    private val hourFloor = field("minimumNetPerHourEgp", 0.0, 100_000.0, 0.0..500.0, listOf(-0.01, 100_000.0.nextUp()),
        get = { it.minimumNetPerHourEgp }, set = { i, v -> i.copy(minimumNetPerHourEgp = v) })
    private val kmFloor = field("minimumNetPerKmEgp", 0.0, 10_000.0, 0.0..50.0, listOf(-0.01, 10_000.0.nextUp()),
        get = { it.minimumNetPerKmEgp }, set = { i, v -> i.copy(minimumNetPerKmEgp = v) })
    private val commission = field("commissionPercent", 0.0, 100.0, 0.0..30.0, listOf(-0.01, 100.0.nextUp(), 250.0),
        get = { it.commissionPercent }, set = { i, v -> i.copy(commissionPercent = v) })

    /** The eight inputs that feed the economics kernel (besides fare basis and commission). */
    private val economicFields = listOf(fare, pickup, trip, emptyReturn, duration, consumption, fuelPrice, maintenance, otherCost)
    private val floorFields = listOf(hourFloor, kmFloor)

    private fun isGross(input: ShiftDecisionInput) = input.fareBasis.value == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE

    /** Every sourced numeric field the engine reads for this input's basis. */
    private fun fieldsFor(input: ShiftDecisionInput): List<SField> =
        economicFields + floorFields + if (isGross(input)) listOf(commission) else emptyList()

    // ---------------------------------------------------------------- generators

    private val noValue = SourcedValue<Double>(null, null)
    private val allSources = ShiftInputSource.values().toList()

    private fun sourced(random: Random, value: Double) = SourcedValue(value, random.pick(allSources))

    private fun drawReady(random: Random, field: SField): Double = when (random.nextInt(16)) {
        0 -> field.readyMin
        1 -> field.highestValid
        else -> random.doubleIn(field.readyMin, field.highestValid)
    }

    private fun toUnified(input: ShiftDecisionInput) = UnifiedRideEconomicsInput(
        fareEgp = input.fareEgp.value,
        fareBasis = when (input.fareBasis.value) {
            ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE -> RideOfferFareBasis.GROSS_BEFORE_PLATFORM_FEE
            ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE -> RideOfferFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
            null -> null
        },
        platformFeePercent = input.commissionPercent.value,
        pickupDistanceKm = input.pickupDistanceKm.value,
        tripDistanceKm = input.tripDistanceKm.value,
        emptyReturnDistanceKm = input.emptyReturnDistanceKm.value,
        durationMinutes = input.totalDurationMinutes.value,
        fuelConsumptionLitersPer100Km = input.fuelConsumptionLitersPer100Km.value,
        fuelPriceEgpPerLiter = input.fuelPriceEgpPerLiter.value,
        maintenanceCostEgpPerKm = input.maintenanceCostEgpPerKm.value,
        otherCostsEgp = input.otherCostEgp.value,
    )

    private fun withFloors(input: ShiftDecisionInput, perHour: Double, perKm: Double): ShiftDecisionInput =
        kmFloor.set(
            hourFloor.set(input, SourcedValue(perHour, hourFloor.get(input).source ?: ShiftInputSource.VEHICLE_PROFILE)),
            SourcedValue(perKm, kmFloor.get(input).source ?: ShiftInputSource.VEHICLE_PROFILE),
        )

    /**
     * A fully sourced, legal input. Floors are derived from the ride's own net rates (scaled by a
     * random factor in [0, 2], exactly 1 one time in six) so accept / wait / skip all occur and the
     * inclusive boundary is hit often.
     */
    private fun readyInput(
        random: Random,
        basis: ShiftFareBasis = if (random.nextBoolean()) {
            ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE
        } else {
            ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
        },
        realistic: Boolean = random.nextInt(5) != 0,
    ): ShiftDecisionInput {
        var input = ShiftDecisionInput(
            fareEgp = noValue,
            fareBasis = SourcedValue(basis, random.pick(allSources)),
            commissionPercent = noValue,
            pickupDistanceKm = noValue, tripDistanceKm = noValue, emptyReturnDistanceKm = noValue,
            totalDurationMinutes = noValue, fuelConsumptionLitersPer100Km = noValue, fuelPriceEgpPerLiter = noValue,
            maintenanceCostEgpPerKm = noValue, otherCostEgp = noValue,
            minimumNetPerHourEgp = noValue, minimumNetPerKmEgp = noValue,
        )
        for (field in economicFields) {
            val value = if (realistic) random.doubleIn(maxOf(field.realisticMin, field.readyMin), field.realisticMax) else drawReady(random, field)
            input = field.set(input, sourced(random, value))
        }
        if (basis == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE) {
            val value = if (realistic) random.doubleIn(commission.realisticMin, commission.realisticMax) else drawReady(random, commission)
            input = commission.set(input, sourced(random, value))
        }

        val kernel = UnifiedRideEconomicsEngine.evaluate(toUnified(input))
        check(kernel.status == UnifiedEconomicsStatus.READY) { "generator produced a non-ready input: $kernel for $input" }
        fun scaled(rate: Double, limit: Double, fallbackMax: Double): Double {
            val factor = if (random.nextInt(6) == 0) 1.0 else random.doubleIn(0.0, 2.0)
            return if (rate > 0.0) min(limit, rate * factor) else random.doubleIn(0.0, fallbackMax)
        }
        return withFloors(
            input,
            perHour = scaled(kernel.netPerHourEgp!!, hourFloor.highestValid, 200.0),
            perKm = scaled(kernel.netPerKmEgp!!, kmFloor.highestValid, 20.0),
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun rank(recommendation: ShiftRecommendation): Int = when (recommendation) {
        ShiftRecommendation.SKIP -> 0
        ShiftRecommendation.WAIT -> 1
        ShiftRecommendation.ACCEPT -> 2
        else -> error("only READY results are ranked, got $recommendation")
    }

    private fun numbers(a: ShiftDecisionAssessment) = listOf(
        a.driverPayoutEgp, a.operatingCostEgp, a.netEgp, a.totalDistanceKm, a.netPerHourEgp, a.netPerKmEgp,
    )

    private fun assertNoNumbers(label: String, a: ShiftDecisionAssessment) =
        assertTrue("$label: a non-READY result leaked numbers: $a", numbers(a).all { it == null })

    private fun assertReady(label: String, a: ShiftDecisionAssessment): ShiftDecisionAssessment {
        assertEquals("$label: $a", ShiftDecisionStatus.READY, a.status)
        assertTrue("$label: READY needs ACCEPT/WAIT/SKIP, got ${a.recommendation}", a.recommendation in
            listOf(ShiftRecommendation.ACCEPT, ShiftRecommendation.WAIT, ShiftRecommendation.SKIP))
        assertTrue("$label: nothing missing/invalid in READY", a.missingFields.isEmpty() && a.invalidFields.isEmpty())
        assertTrue("$label: READY needs finite numbers: $a", numbers(a).all { it != null && it.isFinite() })
        return a
    }

    private fun expectedProvenance(input: ShiftDecisionInput): Map<String, ShiftInputSource> {
        val map = linkedMapOf<String, ShiftInputSource>()
        for (field in fieldsFor(input)) map[field.name] = field.get(input).source!!
        map["fareBasis"] = input.fareBasis.source!!
        return map
    }

    private fun mapSources(input: ShiftDecisionInput, change: (ShiftInputSource?) -> ShiftInputSource?): ShiftDecisionInput {
        var result = input.copy(fareBasis = input.fareBasis.copy(source = change(input.fareBasis.source)))
        for (field in economicFields + floorFields + commission) {
            val old = field.get(result)
            result = field.set(result, old.copy(source = change(old.source)))
        }
        return result
    }

    // ---------------------------------------------------------------- properties

    @Test
    fun readyAssessmentIsExactlyTheKernelResultPlusTheDocumentedRecommendation() {
        val tally = mutableMapOf<ShiftRecommendation, Int>()
        PropertyCases.forAll("kernel agreement + recommendation rule", seed = 31) { random, _ ->
            val input = readyInput(random)
            val a = assertReady("input=$input", engine.assess(input))
            val k = UnifiedRideEconomicsEngine.evaluate(toUnified(input))
            assertEquals(UnifiedEconomicsStatus.READY, k.status)

            // The adapter must not add a second formula: numbers are the kernel's, bit for bit.
            assertEquals("payout", k.driverPayoutEgp, a.driverPayoutEgp)
            assertEquals("operating costs", k.operatingCostsEgp, a.operatingCostEgp)
            assertEquals("net", k.netEgp, a.netEgp)
            assertEquals("total km", k.totalDistanceKm, a.totalDistanceKm)
            assertEquals("net per hour", k.netPerHourEgp, a.netPerHourEgp)
            assertEquals("net per km", k.netPerKmEgp, a.netPerKmEgp)

            val net = a.netEgp!!
            val enoughPerHour = a.netPerHourEgp!! >= input.minimumNetPerHourEgp.value!!
            val enoughPerKm = a.netPerKmEgp!! >= input.minimumNetPerKmEgp.value!!
            val expected = when {
                net <= 0.0 -> ShiftRecommendation.SKIP
                enoughPerHour && enoughPerKm -> ShiftRecommendation.ACCEPT
                else -> ShiftRecommendation.WAIT
            }
            assertEquals("input=$input result=$a", expected, a.recommendation)
            if (a.recommendation == ShiftRecommendation.ACCEPT) {
                assertTrue("ACCEPT needs a positive net and both floors met", net > 0.0 && enoughPerHour && enoughPerKm)
            }
            tally.merge(a.recommendation, 1, Int::plus)
        }
        for (recommendation in listOf(ShiftRecommendation.ACCEPT, ShiftRecommendation.WAIT, ShiftRecommendation.SKIP)) {
            assertTrue("generator rarely produced $recommendation: $tally", (tally[recommendation] ?: 0) >= 150)
        }
    }

    @Test
    fun bothFloorsAreInclusiveAndTheSmallestStepAboveEitherOneMakesTheRideWait() {
        var checked = 0
        PropertyCases.forAll("floor boundary", seed = 32) { random, _ ->
            val input = readyInput(random)
            val base = assertReady("input=$input", engine.assess(input))
            if (base.netEgp!! <= 0.0) return@forAll
            val perHour = base.netPerHourEgp!!
            val perKm = base.netPerKmEgp!!
            if (perHour > hourFloor.highestValid || perKm > kmFloor.highestValid) return@forAll
            checked++

            assertEquals("floors equal to the rates must accept", ShiftRecommendation.ACCEPT,
                engine.assess(withFloors(input, perHour, perKm)).recommendation)
            if (perHour.nextUp() <= hourFloor.highestValid) {
                assertEquals("per-hour floor one step above the rate must wait", ShiftRecommendation.WAIT,
                    engine.assess(withFloors(input, perHour.nextUp(), perKm)).recommendation)
            }
            if (perKm.nextUp() <= kmFloor.highestValid) {
                assertEquals("per-km floor one step above the rate must wait", ShiftRecommendation.WAIT,
                    engine.assess(withFloors(input, perHour, perKm.nextUp())).recommendation)
            }
        }
        assertTrue("boundary property ran on too few cases: $checked", checked >= 500)
    }

    @Test
    fun aLossMakingRideIsNeverAcceptedWhateverTheFloors() {
        PropertyCases.forAll("loss is never accepted", seed = 33) { random, _ ->
            // Fare of one piastre against at least one pound of extra cost: net is certainly negative.
            val base = readyInput(random)
            val losing = otherCost.set(
                fare.set(base, SourcedValue(0.01, fare.get(base).source)),
                SourcedValue(random.doubleIn(1.0, 1_000.0), otherCost.get(base).source),
            )
            for ((perHour, perKm) in listOf(0.0 to 0.0, hourFloor.realisticMax to 0.0, 0.0 to kmFloor.realisticMax)) {
                val a = assertReady("floors $perHour/$perKm", engine.assess(withFloors(losing, perHour, perKm)))
                assertTrue("net must be negative: ${a.netEgp}", a.netEgp!! < 0.0)
                assertEquals("a loss is SKIP even with zero floors", ShiftRecommendation.SKIP, a.recommendation)
            }
        }
    }

    @Test
    fun aRideThatExactlyBreaksEvenIsSkippedNotWaitedOrAccepted() {
        // Exactly representable numbers: 5 km x 10 L/100km x 20 EGP/L = 10.0 EGP fuel, no other cost.
        val base = ShiftDecisionInput(
            fareEgp = SourcedValue(10.0, ShiftInputSource.NOTIFICATION),
            fareBasis = SourcedValue(ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE, ShiftInputSource.MANUAL_ENTRY),
            commissionPercent = noValue,
            pickupDistanceKm = SourcedValue(0.0, ShiftInputSource.MANUAL_ENTRY),
            tripDistanceKm = SourcedValue(5.0, ShiftInputSource.NOTIFICATION),
            emptyReturnDistanceKm = SourcedValue(0.0, ShiftInputSource.MANUAL_ENTRY),
            totalDurationMinutes = SourcedValue(60.0, ShiftInputSource.NOTIFICATION),
            fuelConsumptionLitersPer100Km = SourcedValue(10.0, ShiftInputSource.VEHICLE_PROFILE),
            fuelPriceEgpPerLiter = SourcedValue(20.0, ShiftInputSource.MANUAL_ENTRY),
            maintenanceCostEgpPerKm = SourcedValue(0.0, ShiftInputSource.VEHICLE_PROFILE),
            otherCostEgp = SourcedValue(0.0, ShiftInputSource.MANUAL_ENTRY),
            minimumNetPerHourEgp = SourcedValue(0.0, ShiftInputSource.VEHICLE_PROFILE),
            minimumNetPerKmEgp = SourcedValue(0.0, ShiftInputSource.VEHICLE_PROFILE),
        )
        val a = assertReady("break-even", engine.assess(base))
        assertEquals(0.0, a.netEgp!!, 0.0)
        assertEquals(ShiftRecommendation.SKIP, a.recommendation)
        // One piastre more fare makes it profitable, and zero floors then accept it.
        val profitable = engine.assess(fare.set(base, SourcedValue(10.01, ShiftInputSource.NOTIFICATION)))
        assertEquals(ShiftRecommendation.ACCEPT, profitable.recommendation)
    }

    @Test
    fun raisingEitherFloorCanOnlyTakeAwayAnAcceptAndNeverChangesTheNumbers() {
        PropertyCases.forAll("floor monotonicity", seed = 34) { random, _ ->
            val input = readyInput(random)
            val perHour1 = hourFloor.get(input).value!!
            val perKm1 = kmFloor.get(input).value!!
            fun bump(value: Double, limit: Double) =
                if (random.nextInt(3) == 0) value else min(limit, value + random.doubleIn(0.0, max(1.0, value)))
            val perHour2 = bump(perHour1, hourFloor.highestValid)
            val perKm2 = bump(perKm1, kmFloor.highestValid)

            val low = assertReady("floors $perHour1/$perKm1", engine.assess(input))
            val high = assertReady("floors $perHour2/$perKm2", engine.assess(withFloors(input, perHour2, perKm2)))

            assertEquals("floors never change the economics", low.copy(recommendation = high.recommendation), high)
            assertTrue("raising floors turned ${low.recommendation} into ${high.recommendation}", rank(high.recommendation) <= rank(low.recommendation))
            assertEquals(
                "a floor can never turn SKIP into WAIT/ACCEPT or the reverse",
                low.recommendation == ShiftRecommendation.SKIP, high.recommendation == ShiftRecommendation.SKIP,
            )

            val zero = assertReady("zero floors", engine.assess(withFloors(input, 0.0, 0.0)))
            if (zero.netEgp!! > 0.0) assertEquals("zero floors accept any profitable ride", ShiftRecommendation.ACCEPT, zero.recommendation)
        }
    }

    @Test
    fun aWorseRideNeverGetsABetterRecommendationAndABetterFareNeverGetsAWorseOne() {
        PropertyCases.forAll("recommendation monotonicity", seed = 35) { random, _ ->
            val input = readyInput(random)
            val before = assertReady("input=$input", engine.assess(input))
            val costs = (economicFields - fare) + if (isGross(input)) listOf(commission) else emptyList()

            fun raised(field: SField): ShiftDecisionInput? {
                val old = field.get(input)
                val value = old.value!!
                val step = max(abs(value) * 0.001, 0.001) * random.doubleIn(1.0, 50.0)
                val candidate = min(field.highestValid, value + step)
                return if (candidate > value) field.set(input, old.copy(value = candidate)) else null
            }

            for (field in costs) {
                val worse = raised(field) ?: continue
                val after = assertReady("${field.name} raised", engine.assess(worse))
                assertTrue(
                    "raising ${field.name} improved ${before.recommendation} -> ${after.recommendation}; input=$input worse=$worse",
                    rank(after.recommendation) <= rank(before.recommendation),
                )
            }
            val better = raised(fare)
            if (better != null) {
                val after = assertReady("fare raised", engine.assess(better))
                assertTrue(
                    "raising the fare worsened ${before.recommendation} -> ${after.recommendation}; input=$input",
                    rank(after.recommendation) >= rank(before.recommendation),
                )
            }
        }
    }

    @Test
    fun aValueWithoutASourceOrASourceWithoutAValueIsNeverTrusted() {
        PropertyCases.forAll("provenance gate", seed = 36, cases = 500) { random, _ ->
            val input = readyInput(random)
            val sourcedFields = fieldsFor(input)

            for (field in sourcedFields) {
                val current = field.get(input)
                val broken = listOf<SourcedValue<Double>>(
                    current.copy(source = null),
                    current.copy(value = null),
                    noValue,
                )
                for (variant in broken) {
                    val a = engine.assess(field.set(input, variant))
                    assertEquals("${field.name}=$variant: $a", ShiftDecisionStatus.NEEDS_DATA, a.status)
                    assertEquals(ShiftRecommendation.NEEDS_DATA, a.recommendation)
                    assertEquals("only ${field.name} is untrusted: ${a.missingFields}", setOf(field.name), a.missingFields.toSet())
                    assertTrue(a.invalidFields.isEmpty())
                    assertNoNumbers("${field.name}=$variant", a)
                    assertTrue("untrusted field must not appear in provenance", field.name !in a.provenance)
                }
            }
            val brokenBasis = listOf<SourcedValue<ShiftFareBasis>>(
                input.fareBasis.copy(source = null),
                input.fareBasis.copy(value = null),
                SourcedValue<ShiftFareBasis>(null, null),
            )
            for (variant in brokenBasis) {
                val a = engine.assess(input.copy(fareBasis = variant))
                assertEquals("fareBasis=$variant: $a", ShiftDecisionStatus.NEEDS_DATA, a.status)
                assertTrue("fareBasis must be reported: ${a.missingFields}", "fareBasis" in a.missingFields)
                assertNoNumbers("fareBasis=$variant", a)
            }
        }
    }

    @Test
    fun commissionIsIgnoredEntirelyForDriverPayoutFares() {
        PropertyCases.forAll("payout basis ignores commission", seed = 37) { random, _ ->
            val input = readyInput(random, basis = ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE)
            val reference = assertReady("input=$input", engine.assess(commission.set(input, noValue)))
            val source = random.pick(allSources)
            val noise = listOf<SourcedValue<Double>>(
                noValue,
                SourcedValue(12.5, source), SourcedValue(100.0, source), SourcedValue(250.0, source),
                SourcedValue(-40.0, source), SourcedValue(Double.NaN, source), SourcedValue(Double.POSITIVE_INFINITY, source),
                SourcedValue(10.0, null), SourcedValue<Double>(null, source),
            )
            for (variant in noise) {
                assertEquals(
                    "commission=$variant must not change a driver-payout result",
                    reference,
                    engine.assess(commission.set(input, variant)),
                )
            }
            assertTrue("commission is not provenance for a payout fare", "commissionPercent" !in reference.provenance)
        }
    }

    @Test
    fun sourcesAreProvenanceOnlyAndNeverChangeANumberOrARecommendation() {
        PropertyCases.forAll("sources are provenance only", seed = 38) { random, _ ->
            val input = readyInput(random)
            val other = mapSources(input) { old ->
                // Unsupplied fields (no source) stay unsupplied; every supplied source changes.
                old?.let { allSources[(it.ordinal + 1 + random.nextInt(allSources.size - 1)) % allSources.size] }
            }
            val first = assertReady("input=$input", engine.assess(input))
            val second = assertReady("other sources", engine.assess(other))

            assertEquals("sources changed the decision", first.copy(provenance = emptyMap()), second.copy(provenance = emptyMap()))
            assertEquals("provenance must be exactly the supplied fields and their sources", expectedProvenance(input), first.provenance)
            assertEquals(expectedProvenance(other), second.provenance)
        }
    }

    @Test
    fun arbitraryInputsNeverCrashAndFailClosedWithTheRightStatus() {
        val statuses = mutableMapOf<ShiftDecisionStatus, Int>()
        PropertyCases.forAll("garbage in, fail closed out", seed = 39) { random, _ ->
            val basisValue = when (random.nextInt(10)) {
                0 -> null
                in 1..5 -> ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE
                else -> ShiftFareBasis.DRIVER_PAYOUT_AFTER_PLATFORM_FEE
            }
            val basisSource = if (random.nextInt(10) == 0) null else random.pick(allSources)
            var input = ShiftDecisionInput(
                fareEgp = noValue, fareBasis = SourcedValue(basisValue, basisSource), commissionPercent = noValue,
                pickupDistanceKm = noValue, tripDistanceKm = noValue, emptyReturnDistanceKm = noValue,
                totalDurationMinutes = noValue, fuelConsumptionLitersPer100Km = noValue, fuelPriceEgpPerLiter = noValue,
                maintenanceCostEgpPerKm = noValue, otherCostEgp = noValue,
                minimumNetPerHourEgp = noValue, minimumNetPerKmEgp = noValue,
            )
            val gross = basisValue == ShiftFareBasis.GROSS_BEFORE_PLATFORM_FEE
            val expectedMissing = linkedSetOf<String>()
            val expectedInvalid = linkedSetOf<String>()
            if (basisValue == null || basisSource == null) expectedMissing += "fareBasis"

            // One third of the cases are fully clean, one third corrupt exactly one field, the rest
            // corrupt each field with probability 1/7, so every outcome is exercised often.
            val mode = random.nextInt(3)
            val allFields = economicFields + floorFields + commission
            val victim = random.pick(allFields)
            for (field in allFields) {
                val read = field !== commission || gross
                val corrupt = when (mode) {
                    0 -> false
                    1 -> field === victim
                    else -> random.nextInt(7) == 0
                }
                val sourced: SourcedValue<Double> = if (!corrupt) {
                    SourcedValue(drawReady(random, field), random.pick(allSources))
                } else {
                    when (random.nextInt(5)) {
                        0 -> noValue
                        1 -> SourcedValue(drawReady(random, field), null)
                        2 -> SourcedValue<Double>(null, random.pick(allSources))
                        3 -> SourcedValue(random.pick(field.illegal), random.pick(allSources))
                        else -> SourcedValue(field.lowestValid, random.pick(allSources)) // adapter-legal edge (0 km trip)
                    }
                }
                input = field.set(input, sourced)
                if (!read) continue
                val value = sourced.value
                if (value == null || sourced.source == null) expectedMissing += field.name
                else if (!field.isLegal(value)) expectedInvalid += field.name
            }

            val a = engine.assess(input)
            statuses.merge(a.status, 1, Int::plus)
            val label = "input=$input result=$a"
            when {
                expectedMissing.isNotEmpty() -> {
                    assertEquals(label, ShiftDecisionStatus.NEEDS_DATA, a.status)
                    assertEquals(label, ShiftRecommendation.NEEDS_DATA, a.recommendation)
                    assertEquals(label, expectedMissing, a.missingFields.toSet())
                    assertTrue("invalid fields are a subset of the truly invalid ones: $label", expectedInvalid.containsAll(a.invalidFields))
                }
                expectedInvalid.isNotEmpty() -> {
                    assertEquals(label, ShiftDecisionStatus.INVALID_INPUT, a.status)
                    assertEquals(label, ShiftRecommendation.INVALID_INPUT, a.recommendation)
                    assertEquals(label, expectedInvalid, a.invalidFields.toSet())
                    assertTrue(label, a.missingFields.isEmpty())
                }
                input.tripDistanceKm.value == 0.0 -> {
                    // Legal for the adapter's range check, rejected by the kernel (trip must be > 0).
                    assertEquals(label, ShiftDecisionStatus.INVALID_INPUT, a.status)
                    assertEquals(label, ShiftRecommendation.INVALID_INPUT, a.recommendation)
                    assertTrue(label, a.invalidFields.isNotEmpty())
                }
                else -> assertReady(label, a)
            }
            if (a.status != ShiftDecisionStatus.READY) {
                assertNoNumbers(label, a)
                assertTrue("provenance must not contain a missing field: $label", a.provenance.keys.none { it in expectedMissing })
            }
        }
        for (status in ShiftDecisionStatus.values()) {
            assertTrue("generator rarely produced $status: $statuses", (statuses[status] ?: 0) >= 100)
        }
    }

    @Test
    fun aZeroKilometreTripPassesTheRangeCheckButIsRejectedWithoutCrashing() {
        PropertyCases.forAll("zero trip", seed = 40, cases = 300) { random, _ ->
            val input = trip.set(readyInput(random), sourced(random, 0.0))
            val a = engine.assess(input)
            assertEquals("input=$input", ShiftDecisionStatus.INVALID_INPUT, a.status)
            assertEquals(ShiftRecommendation.INVALID_INPUT, a.recommendation)
            assertTrue("something must be reported as invalid", a.invalidFields.isNotEmpty())
            assertTrue(a.missingFields.isEmpty())
            assertNoNumbers("zero trip", a)
        }
    }

    @Test
    fun theDecisionIsDeterministicAndIndependentOfTheEngineInstance() {
        PropertyCases.forAll("determinism", seed = 41) { random, _ ->
            val input = readyInput(random)
            val first = engine.assess(input)
            ShiftDecisionEngine().assess(readyInput(random)) // unrelated call on another instance
            assertEquals("input=$input", first, engine.assess(input))
            assertEquals("input=$input", first, ShiftDecisionEngine().assess(input.copy()))
            assertNull("READY never reports problems", first.missingFields.firstOrNull())
        }
    }
}
