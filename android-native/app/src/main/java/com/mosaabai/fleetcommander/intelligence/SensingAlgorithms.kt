package com.mosaabai.fleetcommander.intelligence

/**
 * Family 1 — Sensing & Cleaning (الاستشعار والتنظيف).
 *
 * Ten algorithms that read the confirmed trip series and say how healthy the
 * driver's current earning rhythm is. They are read-only: they never edit,
 * delete or re-price a recorded ride. The artifact's own "duplicate cleaner"
 * only reports suspected duplicates and leaves deletion to the driver, and this
 * port keeps that boundary.
 *
 * Formulas are ported one-to-one from the artifact so the numbers on the phone
 * match the numbers he already saw in the page.
 */
object SensingAlgorithms {
    const val MINIMUM_TRIPS = 3
    const val MINIMUM_TRIPS_FOR_QUARTILES = 4
    const val MINIMUM_TRIPS_FOR_KALMAN = 2
    private const val KALMAN_INITIAL_ERROR = 100.0
    private const val KALMAN_MEASUREMENT_NOISE = 400.0
    private const val KALMAN_PROCESS_NOISE = 25.0

    private val exponentialAverage = AlgorithmDefinition(
        id = "ema",
        arabicName = "المتوسط الأسي",
        englishName = "EMA",
        family = IntelligenceFamily.SENSING,
        inputArabic = "صافي الرحلات بالترتيب",
        explainArabic = "يُرجّح الرحلات الأخيرة لقراءة إيقاعك الحالي لا ماضيك.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val ema = IntelligenceMath.exponentialMovingAverage(nets)
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(ema, IntelligenceMath.mean(nets)),
                valueArabic = "EMA " + IntelligenceMath.format(ema, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val simpleAverage = AlgorithmDefinition(
        id = "sma",
        arabicName = "المتوسط البسيط",
        englishName = "SMA",
        family = IntelligenceFamily.SENSING,
        inputArabic = "صافي آخر ٥ رحلات",
        explainArabic = "متوسط آخر خمس رحلات مقابل متوسط اليوم كله.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val simple = IntelligenceMath.mean(nets.takeLast(5))
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(simple, IntelligenceMath.mean(nets)),
                valueArabic = "SMA " + IntelligenceMath.format(simple, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val weightedAverage = AlgorithmDefinition(
        id = "wma",
        arabicName = "المتوسط الموزون",
        englishName = "Weighted MA",
        family = IntelligenceFamily.SENSING,
        inputArabic = "صافي الرحلات بأوزان متصاعدة",
        explainArabic = "الأحدث وزناً أكبر، فيكشف تحسّن الإيقاع مبكراً.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            var weightedTotal = 0.0
            var weightSum = 0.0
            nets.forEachIndexed { index, net ->
                val weight = index + 1.0
                weightedTotal += net * weight
                weightSum += weight
            }
            val weighted = if (weightSum == 0.0) 0.0 else weightedTotal / weightSum
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(weighted, IntelligenceMath.mean(nets)),
                valueArabic = "WMA " + IntelligenceMath.format(weighted, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val kalmanRhythm = AlgorithmDefinition(
        id = "kalman",
        arabicName = "مرشح كالمان — تنعيم الإيقاع",
        englishName = "Kalman Filter",
        family = IntelligenceFamily.SENSING,
        inputArabic = "صافي الرحلات + ضوضاء القياس",
        explainArabic = "يحدّث تقدير الإيقاع بكل رحلة ويتجاهل جزءاً من الضوضاء.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS_FOR_KALMAN) {
                return@algorithm AlgorithmOutcome.Missing(
                    listOf("رحلات مكتملة (${nets.size}/$MINIMUM_TRIPS_FOR_KALMAN)"),
                )
            }
            var estimate = nets.first()
            var error = KALMAN_INITIAL_ERROR
            for (index in 1 until nets.size) {
                val gain = error / (error + KALMAN_MEASUREMENT_NOISE)
                estimate += gain * (nets[index] - estimate)
                error = (1.0 - gain) * error + KALMAN_PROCESS_NOISE
            }
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(estimate, IntelligenceMath.mean(nets)),
                valueArabic = "إيقاع منقّح " + IntelligenceMath.format(estimate, 0) + " جنيه/رحلة",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size, bonus = 5.0),
                evidenceCount = nets.size,
            )
        },
    )

    private val medianFilter = AlgorithmDefinition(
        id = "median-filter",
        arabicName = "مرشح الوسيط",
        englishName = "Median Filter",
        family = IntelligenceFamily.SENSING,
        inputArabic = "صافي الرحلات",
        explainArabic = "الوسيط يقاوم رحلة شاذة واحدة تفسد المتوسط.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val median = IntelligenceMath.median(nets)
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.ratioScore(median, IntelligenceMath.mean(nets)),
                valueArabic = "وسيط " + IntelligenceMath.format(median, 0) + " جنيه",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val interquartileOutliers = AlgorithmDefinition(
        id = "iqr",
        arabicName = "كشف الشذوذ بالربيعيات",
        englishName = "Outlier IQR",
        family = IntelligenceFamily.SENSING,
        inputArabic = "توزيع صافي الرحلات",
        explainArabic = "يعدّ الرحلات خارج نطاق الربيعيات شذوذاً يجب مراجعته.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS_FOR_QUARTILES) {
                return@algorithm AlgorithmOutcome.Missing(
                    listOf("رحلات مكتملة (${nets.size}/$MINIMUM_TRIPS_FOR_QUARTILES) لحساب الربيعيات"),
                )
            }
            val firstQuartile = IntelligenceMath.quantile(nets, 0.25)
            val thirdQuartile = IntelligenceMath.quantile(nets, 0.75)
            val spread = thirdQuartile - firstQuartile
            val lowerFence = firstQuartile - 1.5 * spread
            val upperFence = thirdQuartile + 1.5 * spread
            val outliers = nets.count { it < lowerFence || it > upperFence }
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(100.0 - outliers.toDouble() / nets.size * 160.0),
                valueArabic = "شاذة $outliers من ${nets.size}",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val standardScore = AlgorithmDefinition(
        id = "zscore",
        arabicName = "الدرجة المعيارية",
        englishName = "Z-Score",
        family = IntelligenceFamily.SENSING,
        inputArabic = "آخر رحلة مقابل المتوسط والانحراف",
        explainArabic = "كم انحرافاً تبعد آخر رحلة عن معتادك؟",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val deviation = IntelligenceMath.standardDeviation(nets)
            if (deviation <= 0.0) {
                return@algorithm AlgorithmOutcome.Invalid(
                    "لا يوجد تباين في صافي الرحلات بعد — الدرجة المعيارية غير معرّفة.",
                )
            }
            val zScore = (nets.last() - IntelligenceMath.mean(nets)) / deviation
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(50.0 + zScore * 22.0),
                valueArabic = "Z = " + IntelligenceMath.format(zScore, 2),
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val rhythmChangeCusum = AlgorithmDefinition(
        id = "cusum",
        arabicName = "كشف تغيّر الإيقاع",
        englishName = "CUSUM",
        family = IntelligenceFamily.SENSING,
        inputArabic = "انحرافات الصافي التراكمية",
        explainArabic = "يجمع الانحرافات الصغيرة ليكشف تحوّلاً حقيقياً في الإيقاع.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val average = IntelligenceMath.mean(nets)
            var rising = 0.0
            var falling = 0.0
            nets.forEach { net ->
                rising = maxOf(0.0, rising + net - average)
                falling = minOf(0.0, falling + net - average)
            }
            val denominator = maxOf(1.0, average)
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(50.0 + (rising + falling) / denominator * 18.0),
                valueArabic = "صعود " + IntelligenceMath.format(rising, 0) + " • هبوط " +
                    IntelligenceMath.format(falling, 0),
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val zoneEntropy = AlgorithmDefinition(
        id = "entropy",
        arabicName = "إنتروبيا الطلب",
        englishName = "Entropy Demand",
        family = IntelligenceFamily.SENSING,
        inputArabic = "توزيع الرحلات على المناطق",
        explainArabic = "طلب مركّز في منطقة واحدة أوضح من طلب مشتت.",
        run = algorithm@ { snapshot ->
            val nets = snapshot.nets
            if (nets.size < MINIMUM_TRIPS) return@algorithm missingTrips(nets.size)
            val zoneKeys = snapshot.trips.mapNotNull { it.zoneId }
            if (zoneKeys.isEmpty()) {
                return@algorithm AlgorithmOutcome.Missing(
                    listOf("منطقة مسجلة لكل رحلة مكتملة"),
                )
            }
            val counts = zoneKeys.groupingBy { it }.eachCount()
            val total = zoneKeys.size.toDouble()
            var entropy = 0.0
            counts.values.forEach { count ->
                val share = count / total
                entropy -= share * IntelligenceMath.log2(share)
            }
            val maximumEntropy = IntelligenceMath.log2(maxOf(2.0, counts.size.toDouble()))
            if (maximumEntropy <= 0.0) {
                return@algorithm AlgorithmOutcome.Invalid(
                    "تعذّر حساب أقصى إنتروبيا لعدد المناطق المسجلة.",
                )
            }
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(100.0 - entropy / maximumEntropy * 70.0),
                valueArabic = "إنتروبيا " + IntelligenceMath.format(entropy, 2) + " بت",
                confidencePercent = IntelligenceMath.confidencePercent(nets.size),
                evidenceCount = nets.size,
            )
        },
    )

    private val signalFreshness = AlgorithmDefinition(
        id = "freshness",
        arabicName = "حداثة الإشارة",
        englishName = "Signal Freshness",
        family = IntelligenceFamily.SENSING,
        inputArabic = "دقائق منذ آخر نشاط مؤكد",
        explainArabic = "إشارة قديمة تعني قراراً أعمى — الحداثة جزء من الثقة.",
        run = algorithm@ { snapshot ->
            val idleMinutes = snapshot.idleMinutes
                ?: return@algorithm AlgorithmOutcome.Missing(listOf("آخر نشاط مؤكد"))
            AlgorithmOutcome.Computed(
                score = IntelligenceMath.clampScore(100.0 - idleMinutes * 1.6),
                valueArabic = "آخر نشاط قبل " + IntelligenceMath.format(idleMinutes, 0) + " دقيقة",
                confidencePercent = IntelligenceMath.confidencePercent(snapshot.completedTripCount),
                evidenceCount = snapshot.completedTripCount,
            )
        },
    )

    /** Declared last so every definition above is initialised before the list is built. */
    val definitions: List<AlgorithmDefinition> = listOf(
        exponentialAverage,
        simpleAverage,
        weightedAverage,
        kalmanRhythm,
        medianFilter,
        interquartileOutliers,
        standardScore,
        rhythmChangeCusum,
        zoneEntropy,
        signalFreshness,
    )

    private fun missingTrips(recorded: Int): AlgorithmOutcome.Missing =
        AlgorithmOutcome.Missing(listOf("رحلات مكتملة ($recorded/$MINIMUM_TRIPS)"))
}
