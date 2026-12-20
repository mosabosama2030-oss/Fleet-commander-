package com.mosaabai.fleetcommander.testing

import kotlin.random.Random

/**
 * Minimal deterministic property-test runner for the pure-Kotlin unit tests.
 *
 * It has no third-party dependency and no wall-clock or global randomness: every case gets its
 * own [Random] derived from (seed, case index), so the same source always checks the same cases
 * and a failure message such as `seed=11, case=842` is enough to replay exactly that one case
 * with [caseRandom].
 */
object PropertyCases {
    const val DEFAULT_CASES = 2_000

    /** The generator used for one case. Use it to replay a failure printed by [forAll]. */
    fun caseRandom(seed: Long, case: Int): Random = Random(seed * 1_000_003L + case)

    /**
     * Runs [property] for [cases] independent generated cases. Any assertion failure or crash
     * is rethrown with the property name, seed and case index so it can be reproduced.
     */
    fun forAll(
        name: String,
        seed: Long,
        cases: Int = DEFAULT_CASES,
        property: (random: Random, case: Int) -> Unit,
    ) {
        for (case in 0 until cases) {
            try {
                property(caseRandom(seed, case), case)
            } catch (failure: Throwable) {
                throw AssertionError(
                    "Property '$name' failed (seed=$seed, case=$case): ${failure.message}",
                    failure,
                )
            }
        }
    }
}

/** Uniform value in [min, max]. */
fun Random.doubleIn(min: Double, max: Double): Double =
    (min + nextDouble() * (max - min)).coerceIn(min, max)

/** Uniform pick from a non-empty list. */
fun <T> Random.pick(values: List<T>): T = values[nextInt(values.size)]
