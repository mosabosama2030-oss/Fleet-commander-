package com.mosaabai.fleetcommander.intelligence

/**
 * GENERATED FILE - do not edit by hand.
 *
 * Produced by tools/parity/run-artifact-parity.mjs, which runs the driver's own
 * page (android-native/docs/intelligence-source-page-2026-12-26.html) and records what it returns. The Kotlin port must
 * reproduce these numbers exactly; if a constant changes on either side, this fails.
 *
 * Layer 2 - the driver's own output for each fixed snapshot below.
 */
object L2ParityFixture {
    data class ParityRow(
        val algorithmId: String,
        val score: Double,
        val confidence: Double,
        val valueArabic: String,
    )

    object TYPICAL {
        val tripsNet = listOf(45.0, 62.0, 38.0, 71.0, 55.0, 28.0, 80.0, 49.0)
        val tripsKm = listOf(12.0, 18.0, 9.0, 22.0, 15.0, 7.0, 25.0, 13.0)
        val tripsFuel = listOf(12.0, 17.0, 9.0, 21.0, 15.0, 7.0, 24.0, 13.0)
        const val OTHER_EXPENSES_EGP = 65.0
        const val FUEL_EXPENSES_EGP = 40.0
        const val ELAPSED_HOURS = 5.0
        const val TARGET_EGP = 500.0
        const val IDLE_MINUTES = 18.0

        /** What the driver's page produced for this snapshot, verbatim. */
        val rows = listOf(
            ParityRow("egp-km", 35.371900826, 95.000000000, "3.54 جنيه/كم"),
            ParityRow("egp-hour", 100.000000000, 85.000000000, "85.6 جنيه/ساعة"),
            ParityRow("marginal", 78.863905325, 85.000000000, "تكلفة حدية 1.63 مقابل عائد 3.77 جنيه/كم"),
            ParityRow("breakeven", 100.000000000, 90.000000000, "صافي 428 مقابل تكلفة 223 جنيه"),
            ParityRow("margin-safety", 83.528037383, 85.000000000, "هامش 48٪"),
            ParityRow("sharpe", 100.000000000, 85.000000000, "Sharpe 3.33"),
            ParityRow("var", 16.635514019, 85.000000000, "VaR١٠٪ عند 28 جنيه"),
            ParityRow("kelly", 0.000000000, 85.000000000, "Kelly 0٪ من الجهد"),
            ParityRow("pareto", 100.000000000, 85.000000000, "8 رحلة على الجبهة"),
            ParityRow("opportunity", 88.700800000, 85.000000000, "فرصة ضائعة ≈ 26 جنيه"),
        )
    }

    object SHIFT_NOT_STARTED {
        val tripsNet = listOf(52.0, 33.0)
        val tripsKm = listOf(14.0, 8.0)
        val tripsFuel = listOf(13.0, 8.0)
        const val OTHER_EXPENSES_EGP = 30.0
        const val FUEL_EXPENSES_EGP = 30.0
        const val ELAPSED_HOURS = 0.0
        const val TARGET_EGP = 500.0
        const val IDLE_MINUTES = 0.0

        /** What the driver's page produced for this snapshot, verbatim. */
        val rows = listOf(
            ParityRow("egp-km", 38.636363636, 54.000000000, "3.86 جنيه/كم"),
            ParityRow("egp-hour", 17.000000000, 44.000000000, "0.0 جنيه/ساعة"),
            ParityRow("marginal", 48.782608696, 44.000000000, "تكلفة حدية 2.88 مقابل عائد 4.13 جنيه/كم"),
            ParityRow("breakeven", 65.061728395, 49.000000000, "صافي 85 مقابل تكلفة 81 جنيه"),
            ParityRow("margin-safety", 53.294117647, 44.000000000, "هامش 5٪"),
            ParityRow("sharpe", 100.000000000, 44.000000000, "Sharpe 4.47"),
            ParityRow("var", 34.352941176, 44.000000000, "VaR١٠٪ عند 33 جنيه"),
            ParityRow("kelly", 0.000000000, 44.000000000, "Kelly 0٪ من الجهد"),
            ParityRow("pareto", 100.000000000, 44.000000000, "2 رحلة على الجبهة"),
            ParityRow("opportunity", 100.000000000, 44.000000000, "فرصة ضائعة ≈ 0 جنيه"),
        )
    }

}
