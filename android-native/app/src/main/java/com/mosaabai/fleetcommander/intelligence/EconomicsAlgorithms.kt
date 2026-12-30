package com.mosaabai.fleetcommander.intelligence

/**
 * Family 2 — Economics (الاقتصاد).
 *
 * Ten algorithms that read the day's money: what a kilometre earns, what an hour
 * earns, what the marginal kilometre costs, whether the day is covered, how much
 * room is left before it turns into a loss, and what waiting costs.
 *
 * Four of the ten are the numbers the app already computes, placed on the
 * artifact's 0–100 scale: [netPerKilometer], [netPerHour], [marginalCost] and
 * [breakEven] read the same shift totals that `UnifiedRideEconomicsEngine` and
 * `VehicleOperatingCostEngine` own, and add no second definition of net or cost.
 * The other six are day-level statistics the app did not have before.
 *
 * Every formula, threshold and multiplier is the driver's, ported one-to-one from
 * `android-native/docs/intelligence-source-page-2026-12-26.html`. The parity test
 * `EconomicsParityTest` pins them against that page's own output, so a changed
 * constant fails the build instead of quietly moving his numbers.
 *
 * Two boundaries this family keeps:
 *  - A field the app never measured is `null` and the algorithm returns
 *    [AlgorithmOutcome.Missing] with the Arabic name of what is absent. A field
 *    measured as zero (no expenses recorded today, no kilometres driven) is a
 *    real zero and is computed exactly as the page computes it.
 *  - Nothing here changes the live acceptance policy, re-prices a ride, or
 *    deletes data. These are readings, not decisions.
 */
object EconomicsAlgorithms {

    /** The artifact's acceptance line: a kilometre must net this much. */
    const val ACCEPTANCE_NET_PER_KILOMETER_EGP = 10.0

    /** The artifact's rhythm line: an hour must net this much to reach the goal safely. */
    const val RHYTHM_NET_PER_HOUR_EGP = 82.3

    private const val MARGINAL_SCORE_FACTOR = 34.0
    private const val BREAKEVEN_SCORE_FACTOR = 62.0
    private const val SHARPE_SCORE_FACTOR = 42.0
    private const val MARGIN_SCORE_BASE = 50.0
    private const val MARGIN_SCORE_FACTOR = 0.7
    private const val KELLY_SCORE_FACTOR = 130.0
    private const val PARETO_SCORE_FACTOR = 130.0
    private const val OPPORTUNITY_SCORE_BASE = 100.0
    private const val OPPORTUNITY_SCORE_FACTOR = 220.0
    private const val EGP_PER_HOUR_FALLBACK_THRESHOLD_HOURS = 0.02
    private const val MINIMUM_TRIPS_FOR_DISPERSION = 2

    /**
     * The day as this family reads it, derived once from the snapshot.
     *
     * `null` means "the app does not know". A measured zero stays a zero. Every
     * derivation mirrors the page: total net is the sum of the confirmed trips
     * unless the shift carries its own figure, and net per kilometre and per hour
     * are the page's own ratios of those totals.
     */
    internal data class DayInputs(
        val totalNetEgp: Double?,
        val otherExpensesEgp: Double?,
        val fuelSpentEgp: Double?,
        val kilometers: Double?,
        val elapsedHours: Double?,
        val targetNetEgp: Double?,
        val idleMinutes: Double?,
        val trips: List<IntelligenceTrip>,
    ) {
        val tripCount: Int get() = trips.size

        val nets: List<Double> get() = trips.map { it.netEgp }

        /** Net per kilometre for the day; null when the distance is unknown. */
        val netPerKilometerEgp: Double?
            get() {
                val net = totalNetEgp ?: return null
                val distance = kilometers ?: return null
                return if (distance > 0.0) net / distance else 0.0
            }

        /** Net per hour for the day; null when the elapsed hours are unknown. */
        val netPerHourEgp: Double?
            get() {
                val net = totalNetEgp ?: return null
                val hours = elapsedHours ?: return null
                return if (hours > 0.0) net / hours else 0.0
            }

        /** Per-trip net per kilometre, with a trip that recorded no distance counting as zero. */
        val netPerKilometerPerTrip: List<Double>
            get() = trips.map { trip ->
                val distance = trip.kilometers
                if (distance != null && distance > 0.0) trip.netEgp / distance else 0.0
            }

        companion object {
            fun of(snapshot: IntelligenceSnapshot): DayInputs {
                val shift = snapshot.shift
                val trips = snapshot.trips
                val totalNet = shift.actualNetEgp
                    ?: if (trips.isEmpty()) null else trips.sumOf { it.netEgp }
                val kilometers = if (trips.isEmpty() || trips.any { it.kilometers == null }) {
                    null
                } else {
                    trips.sumOf { it.kilometers ?: 0.0 }
                }
                val fuelFromTrips = if (trips.isEmpty() || trips.any { it.fuelEgp == null }) {
                    null
                } else {
                    trips.sumOf { it.fuelEgp ?: 0.0 }
                }
                return DayInputs(
                    totalNetEgp = totalNet,
                    otherExpensesEgp = shift.otherExpensesEgp,
                    fuelSpentEgp = shift.fuelSpentEgp ?: fuelFromTrips,
                    kilometers = kilometers,
                    elapsedHours = shift.elapsedShiftHours,
                    targetNetEgp = shift.targetNetEgp,
                    idleMinutes = snapshot.idleMinutes,
                    trips = trips,
                )
            }
        }
    }

    private fun missing(vararg inputs: String): AlgorithmOutcome =
        AlgorithmOutcome.Missing(inputs.toList())

    private val netPerKilometer = AlgorithmDefinition(
        id = "egp-km",
        arabicName = "جنيه لكل كيلومتر",
        englishName = "EGP per Km",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "الصافي ÷ الكيلومترات",
        explainArabic = "حد القبول ١٠ جنيه/كم — فوقه الرحلة تعمل لصالحك.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            if (day.totalNetEgp == null) return@algorithm missing("صافي الشيفت")
            if (day.kilometers == null) return@algorithm missing("كيلومترات الرحلات")
            val perKilometer = day.netPerKilometerEgp ?: return@algorithm missing("الكيلومترات المقطوعة")
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(
                    perKilometer / ACCEPTANCE_NET_PER_KILOMETER_EGP * 100.0,
                ),
                valueArabic = IntelligenceMath.format(perKilometer, 2) + " جنيه/كم",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount, bonus = 10.0),
                evidenceCount = day.tripCount,
            )
        },
    )

    private val netPerHour = AlgorithmDefinition(
        id = "egp-hour",
        arabicName = "جنيه لكل ساعة",
        englishName = "EGP per Hour",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "الصافي ÷ ساعات الشيفت",
        explainArabic = "معيار الإيقاع ٨٢٫٣٠ جنيه/ساعة للوصول الآمن للهدف.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val hours = day.elapsedHours ?: return@algorithm missing("ساعات الشيفت المنقضية")
            val net = day.totalNetEgp ?: return@algorithm missing("صافي الشيفت")
            val score = if (hours > EGP_PER_HOUR_FALLBACK_THRESHOLD_HOURS) {
                val perHour = day.netPerHourEgp ?: return@algorithm missing("صافي الشيفت")
                perHour / RHYTHM_NET_PER_HOUR_EGP * 100.0
            } else {
                val target = day.targetNetEgp
                if (target == null || target <= 0.0) return@algorithm missing("هدف الصافي")
                net / target * 100.0
            }
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(score),
                valueArabic = IntelligenceMath.format(day.netPerHourEgp ?: 0.0, 1) + " جنيه/ساعة",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount),
                evidenceCount = day.tripCount,
            )
        },
    )

    private val marginalCost = AlgorithmDefinition(
        id = "marginal",
        arabicName = "التكلفة الحدية",
        englishName = "Marginal Cost",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "وقود ومصاريف آخر رحلة",
        explainArabic = "تكلفة الكيلومتر الإضافي الآن مقابل عائده.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val lastTrip = day.trips.lastOrNull()
                ?: return@algorithm missing("رحلة مكتملة واحدة على الأقل")
            val distance = lastTrip.kilometers
            if (distance == null) return@algorithm missing("كيلومترات آخر رحلة")
            if (distance <= 0.0) {
                // The page reads a zero distance as "no marginal cost to state".
                return@algorithm AlgorithmOutcome.Computed(
                    score = 0.0,
                    valueArabic = "تكلفة حدية 0.00 مقابل عائد 0.00 جنيه/كم",
                    confidencePercent = IntelligenceMath.confidencePercent(day.tripCount),
                    evidenceCount = day.tripCount,
                )
            }
            val fuel = lastTrip.fuelEgp ?: return@algorithm missing("وقود آخر رحلة")
            val expenses = day.otherExpensesEgp ?: return@algorithm missing("مصاريف اليوم")
            val tripCount = maxOf(1, day.tripCount)
            val costPerKilometer = (fuel + expenses / tripCount) / distance
            val revenuePerKilometer = lastTrip.netEgp / distance
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(
                    revenuePerKilometer / maxOf(0.1, costPerKilometer) * MARGINAL_SCORE_FACTOR,
                ),
                valueArabic = "تكلفة حدية " + IntelligenceMath.format(costPerKilometer, 2) +
                    " مقابل عائد " + IntelligenceMath.format(revenuePerKilometer, 2) + " جنيه/كم",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount),
                evidenceCount = day.tripCount,
            )
        },
    )

    private val breakEven = AlgorithmDefinition(
        id = "breakeven",
        arabicName = "نقطة التعادل",
        englishName = "Break-even",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "المصاريف والوقود مقابل الصافي",
        explainArabic = "هل غطّى صافيك تكاليف اليوم فعلاً؟",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val net = day.totalNetEgp ?: return@algorithm missing("صافي الشيفت")
            val expenses = day.otherExpensesEgp ?: return@algorithm missing("مصاريف اليوم")
            val fuel = day.fuelSpentEgp ?: return@algorithm missing("الوقود المصروف")
            val cost = expenses + fuel
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(net / maxOf(1.0, cost) * BREAKEVEN_SCORE_FACTOR),
                valueArabic = "صافي " + IntelligenceMath.format(net, 0) +
                    " مقابل تكلفة " + IntelligenceMath.format(cost, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount, bonus = 5.0),
                evidenceCount = day.tripCount,
            )
        },
    )

    private val marginOfSafety = AlgorithmDefinition(
        id = "margin-safety",
        arabicName = "هامش الأمان",
        englishName = "Margin of Safety",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "الصافي فوق التعادل",
        explainArabic = "كم يمكنك أن تخسر قبل أن يصبح اليوم خسارة؟",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val net = day.totalNetEgp ?: return@algorithm missing("صافي الشيفت")
            val expenses = day.otherExpensesEgp ?: return@algorithm missing("مصاريف اليوم")
            val fuel = day.fuelSpentEgp ?: return@algorithm missing("الوقود المصروف")
            val cost = expenses + fuel
            val marginPercent = if (net > 0.0) (net - cost) / net * 100.0 else 0.0
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(
                    MARGIN_SCORE_BASE + marginPercent * MARGIN_SCORE_FACTOR,
                ),
                valueArabic = "هامش " + IntelligenceMath.format(marginPercent, 0) + "٪",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount),
                evidenceCount = day.tripCount,
            )
        },
    )

    private val sharpe = AlgorithmDefinition(
        id = "sharpe",
        arabicName = "العائد مقابل المخاطرة",
        englishName = "Sharpe-like",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "متوسط الصافي وانحرافه",
        explainArabic = "عائد ثابت أفضل من عائد متقلب بنفس المتوسط.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val nets = day.nets
            if (nets.size < MINIMUM_TRIPS_FOR_DISPERSION) {
                return@algorithm AlgorithmOutcome.Missing(
                    listOf("رحلات مكتملة (${nets.size}/$MINIMUM_TRIPS_FOR_DISPERSION)"),
                )
            }
            val deviation = IntelligenceMath.standardDeviation(nets)
            val ratio = if (deviation > 0.0) IntelligenceMath.mean(nets) / deviation else 1.0
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(ratio * SHARPE_SCORE_FACTOR),
                valueArabic = "Sharpe " + IntelligenceMath.format(ratio, 2),
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val valueAtRisk = AlgorithmDefinition(
        id = "var",
        arabicName = "القيمة المعرضة للمخاطرة",
        englishName = "VaR",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "أسوأ ١٠٪ من الرحلات",
        explainArabic = "الخسارة المحتملة في يوم سيئ من توزيع رحلاتك.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val nets = day.nets
            if (nets.size < MINIMUM_TRIPS_FOR_DISPERSION) {
                return@algorithm AlgorithmOutcome.Missing(
                    listOf("رحلات مكتملة (${nets.size}/$MINIMUM_TRIPS_FOR_DISPERSION)"),
                )
            }
            val worstTenth = IntelligenceMath.quantile(nets, 0.1)
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(worstTenth, IntelligenceMath.mean(nets)),
                valueArabic = "VaR١٠٪ عند " + IntelligenceMath.format(worstTenth, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val kelly = AlgorithmDefinition(
        id = "kelly",
        arabicName = "تخصيص الجهد",
        englishName = "Kelly Criterion",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "نسبة الرحلات الرابحة وعائدها",
        explainArabic = "كم من جهدك تضع في هذا النمط من الرحلات؟",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val trips = day.trips
            if (trips.isEmpty()) return@algorithm missing("رحلة مكتملة واحدة على الأقل")
            if (trips.any { it.kilometers == null }) return@algorithm missing("كيلومترات الرحلات")
            val perKilometer = day.netPerKilometerPerTrip
            val winRate = perKilometer.count { it >= ACCEPTANCE_NET_PER_KILOMETER_EGP }.toDouble() /
                maxOf(1, trips.size)
            val meanRatio = IntelligenceMath.mean(perKilometer) / ACCEPTANCE_NET_PER_KILOMETER_EGP
            val payoff = if (meanRatio != 0.0) meanRatio else 1.0
            val fraction = maxOf(0.0, winRate - (1.0 - winRate) / maxOf(0.1, payoff))
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(fraction * KELLY_SCORE_FACTOR),
                valueArabic = "Kelly " + IntelligenceMath.format(fraction * 100.0, 0) + "٪ من الجهد",
                confidencePercent = IntelligenceMath.confidencePercent(trips.size),
                evidenceCount = trips.size,
            )
        },
    )

    private val pareto = AlgorithmDefinition(
        id = "pareto",
        arabicName = "جبهة باريتو",
        englishName = "Pareto Frontier",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "الرحلات: صافي مقابل كيلومترات",
        explainArabic = "الرحلات غير المهيمن عليها هي نموذجك الأمثل.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val trips = day.trips
            if (trips.isEmpty()) return@algorithm missing("رحلة مكتملة واحدة على الأقل")
            if (trips.any { it.kilometers == null }) return@algorithm missing("كيلومترات الرحلات")
            val dominated = trips.withIndex().count { (index, trip) ->
                trips.withIndex().any { (otherIndex, other) ->
                    otherIndex != index &&
                        other.netEgp >= trip.netEgp &&
                        (other.kilometers ?: 0.0) <= (trip.kilometers ?: 0.0) &&
                        (other.netEgp > trip.netEgp || (other.kilometers ?: 0.0) < (trip.kilometers ?: 0.0))
                }
            }
            val onFrontier = trips.size - dominated
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(
                    onFrontier.toDouble() / maxOf(1, trips.size) * PARETO_SCORE_FACTOR,
                ),
                valueArabic = "$onFrontier رحلة على الجبهة",
                confidencePercent = IntelligenceMath.confidencePercent(trips.size),
                evidenceCount = trips.size,
            )
        },
    )

    private val opportunityCost = AlgorithmDefinition(
        id = "opportunity",
        arabicName = "تكلفة الفرصة",
        englishName = "Opportunity Cost",
        family = IntelligenceFamily.ECONOMICS,
        inputArabic = "أفضل بديل ضائع أثناء الانتظار",
        explainArabic = "كل دقيقة انتظار تُخصم من أفضل بديل متاح.",
        run = algorithm@ { snapshot ->
            val day = DayInputs.of(snapshot)
            val idleMinutes = day.idleMinutes ?: return@algorithm missing("دقائق الانتظار")
            val perHour = day.netPerHourEgp ?: return@algorithm missing("ساعات الشيفت المنقضية")
            val target = day.targetNetEgp
            if (target == null || target <= 0.0) return@algorithm missing("هدف الصافي")
            val lost = idleMinutes / 60.0 * maxOf(perHour, 0.0)
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(
                    OPPORTUNITY_SCORE_BASE - lost / maxOf(1.0, target) * OPPORTUNITY_SCORE_FACTOR,
                ),
                valueArabic = "فرصة ضائعة ≈ " + IntelligenceMath.format(lost, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(day.tripCount),
                evidenceCount = day.tripCount,
            )
        },
    )

    val definitions: List<AlgorithmDefinition> = listOf(
        netPerKilometer,
        netPerHour,
        marginalCost,
        breakEven,
        marginOfSafety,
        sharpe,
        valueAtRisk,
        kelly,
        pareto,
        opportunityCost,
    )
}
