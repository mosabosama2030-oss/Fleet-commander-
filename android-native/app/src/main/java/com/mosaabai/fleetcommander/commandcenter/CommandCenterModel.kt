package com.mosaabai.fleetcommander.commandcenter

/**
 * The command room's numbers.
 *
 * Every value in this file is a demo: no licensed live demand source exists yet,
 * so the screen must say «توضيحي» next to anything that looks like a reading.
 * The offer reader and the verdict engine never read from here.
 */
enum class CommandCenterTheme { DARK, LIGHT }

enum class DemandPlatform { DIDI, UBER, BOTH }

/** One Cairo district as the room shows it. [demo] stays true until a real source exists. */
data class DemandZone(
    val id: String,
    val name: String,
    val surge: Double,
    val demandPercent: Int,
    val cars: Int,
    val lean: DemandPlatform,
    /** Where the district sits on the room's map, as a fraction of its box. */
    val mapX: Float,
    val mapY: Float,
    val demo: Boolean = true,
)

enum class DemandFilter(val labelArabic: String) {
    ALL("الكل"),
    DIDI("DiDi"),
    UBER("Uber"),
    TOP_SURGE("أعلى Surge"),
}

data class ZoneFilterResult(
    val zones: List<DemandZone>,
    val captionArabic: String,
)

/** The six districts the reference screen shows, in its order. */
object CairoDemandDemo {
    val zones: List<DemandZone> = listOf(
        DemandZone("nasr", "مدينة نصر", 3.2, 32, 9, DemandPlatform.DIDI, 0.62f, 0.30f),
        DemandZone("tagamoa", "التجمع الخامس", 2.8, 25, 7, DemandPlatform.UBER, 0.80f, 0.22f),
        DemandZone("heliopolis", "مصر الجديدة", 2.5, 18, 5, DemandPlatform.DIDI, 0.78f, 0.48f),
        DemandZone("mohandessin", "المهندسين", 2.2, 11, 3, DemandPlatform.BOTH, 0.30f, 0.40f),
        DemandZone("zamalek", "الزمالك", 1.9, 7, 2, DemandPlatform.BOTH, 0.40f, 0.62f),
        DemandZone("maadi", "المعادي", 1.8, 7, 2, DemandPlatform.BOTH, 0.66f, 0.72f),
    )

    /** The map draws a district by its id, never by its position in a filtered list. */
    fun zone(id: String): DemandZone? = zones.firstOrNull { it.id == id }

    /** The district the wave card speaks about; null only if the demo list is empty. */
    val topZone: DemandZone? = zones.maxByOrNull { it.surge }

    /** The wave headline names the district it is actually showing. */
    fun waveTitleArabic(zone: DemandZone?): String =
        if (zone == null) "الموجة" else "الموجة في ${zone.name}"

    val totalCars: Int = zones.sumOf { it.cars }

    fun filter(filter: DemandFilter): ZoneFilterResult = when (filter) {
        DemandFilter.ALL -> ZoneFilterResult(zones, "كل المناطق — ${zones.size} منطقة · $totalCars عربية")
        DemandFilter.DIDI -> ZoneFilterResult(
            zones.filter { it.lean != DemandPlatform.UBER },
            "المناطق اللي DiDi أقوى فيها — ${zones.count { it.lean != DemandPlatform.UBER }} منطقة",
        )
        DemandFilter.UBER -> ZoneFilterResult(
            zones.filter { it.lean != DemandPlatform.DIDI },
            "المناطق اللي Uber أقوى فيها — ${zones.count { it.lean != DemandPlatform.DIDI }} منطقة",
        )
        DemandFilter.TOP_SURGE -> ZoneFilterResult(
            zones.sortedByDescending { it.surge },
            "مرتبة بأعلى Surge — الأعلى ${zones.maxOfOrNull { it.surge } ?: 0.0}x",
        )
    }
}

/** Fare → net, with the driver's own fuel and the platform's cut taken out. */
data class NetBreakdown(
    val distanceKm: Double,
    val surge: Double,
    val fareEgp: Double,
    val effectiveFareEgp: Double,
    val fuelEgp: Double,
    val commissionEgp: Double,
    val netEgp: Double,
)

object NetCalculator {

    const val DEFAULT_FUEL_EGP_PER_KM = 1.1
    const val DEFAULT_COMMISSION_PERCENT = 8.0
    const val DEFAULT_DISTANCE_KM = 18.0
    const val DEFAULT_SURGE = 2.2
    const val DEFAULT_BASE_FARE_EGP = 151.0

    /**
     * Uber shows the captain his payout after the platform fee; DiDi, Wasalny and
     * Flex show the gross fare and take their cut. The calculator follows the same
     * rule as the verdict engine so the two never disagree.
     */
    fun commissionPercentFor(platform: DemandPlatform): Double = when (platform) {
        DemandPlatform.UBER -> 0.0
        DemandPlatform.DIDI, DemandPlatform.BOTH -> DEFAULT_COMMISSION_PERCENT
    }

    fun basisArabic(platform: DemandPlatform): String = when (platform) {
        DemandPlatform.UBER -> "أوبر: السعر المعروض صافي بعد رسوم الخدمة — مفيش خصم تاني."
        DemandPlatform.DIDI, DemandPlatform.BOTH -> "ديدي/واصلني/فليكس: السعر إجمالي — بنخصم العمولة."
    }

    fun breakdown(
        distanceKm: Double = DEFAULT_DISTANCE_KM,
        surge: Double = DEFAULT_SURGE,
        baseFareEgp: Double = DEFAULT_BASE_FARE_EGP,
        fuelEgpPerKm: Double = DEFAULT_FUEL_EGP_PER_KM,
        commissionPercent: Double = DEFAULT_COMMISSION_PERCENT,
    ): NetBreakdown {
        val safeDistance = distanceKm.coerceAtLeast(0.0)
        val safeSurge = surge.coerceAtLeast(0.0)
        val effective = baseFareEgp.coerceAtLeast(0.0) * safeSurge
        val fuel = safeDistance * fuelEgpPerKm.coerceAtLeast(0.0)
        val commission = effective * (commissionPercent.coerceAtLeast(0.0) / 100.0)
        return NetBreakdown(
            distanceKm = safeDistance,
            surge = safeSurge,
            fareEgp = baseFareEgp.coerceAtLeast(0.0),
            effectiveFareEgp = effective,
            fuelEgp = fuel,
            commissionEgp = commission,
            netEgp = effective - fuel - commission,
        )
    }
}

/** One algorithm row: what it does, and honestly where it stands today. */
enum class AlgState(val labelArabic: String) {
    WAITING_LOG("بانتظار سجل"),
    WAITING_MAPS("بانتظار خرائط"),
    LOCKED_MONEY_RULES("مقفل: قواعد المال"),
    DETERMINISTIC("قواعد حتمية"),
    DRAFT_NO_PROFIT("مسودة بلا ربح"),
    NO_SOURCE("UNKNOWN: لا مصدر"),
    PROPOSED("مقترح"),
}

data class AlgorithmStatus(
    val id: String,
    val titleArabic: String,
    val descriptionArabic: String,
    val state: AlgState,
)

object CommandCenterAlgorithms {
    val rows: List<AlgorithmStatus> = listOf(
        AlgorithmStatus("ALG-01", "خط أساس شخصي", "عائد الساعة والكيلو مقارنة بأيام مماثلة.", AlgState.WAITING_LOG),
        AlgorithmStatus("ALG-02", "تقدير زمن الوصول", "نطاق زمني بعد معايرة مزود خرائط.", AlgState.WAITING_MAPS),
        AlgorithmStatus("ALG-03", "توقع شخصي مكان×زمن", "أداؤك التاريخي مع نطاق عدم يقين.", AlgState.WAITING_LOG),
        AlgorithmStatus("ALG-04", "تقييم جدوى الفرصة", "مقارنة بالوقت والتكلفة لا الأجرة وحدها.", AlgState.LOCKED_MONEY_RULES),
        AlgorithmStatus("ALG-05", "المنطقة التالية الأفضل", "مقارنة البقاء بالانتقال بعد الخمول.", AlgState.DRAFT_NO_PROFIT),
        AlgorithmStatus("ALG-06", "مخطط الشيفت", "سيناريوهات بدء وراحة وفق تفضيلك.", AlgState.WAITING_LOG),
        AlgorithmStatus("ALG-07", "كشف الشذوذ والتكرار", "رحلة مكررة أو توقيت مستحيل، بقواعد حتمية.", AlgState.DETERMINISTIC),
        AlgorithmStatus("ALG-10", "اقتراح الوجهة", "وجهات مناسبة لسجلك وسياقك.", AlgState.WAITING_LOG),
        AlgorithmStatus("ALG-11", "ترتيب مناطقك", "أداؤك لكل منطقة وفترة مقابل زمن الوصول.", AlgState.WAITING_LOG),
        AlgorithmStatus("ALG-12", "إشارات الطلب المصرح بها", "مصدر وتوقيت لكل إشارة سوق.", AlgState.NO_SOURCE),
        AlgorithmStatus("ALG-13", "تقييم Surge المعلن", "مقارنة الزيادة بالوقت والتكلفة المعروفة.", AlgState.LOCKED_MONEY_RULES),
        AlgorithmStatus("ALG-16", "إعادة تشغيل تاريخية", "اختبار التوصية على بيانات قديمة قبل عرضها.", AlgState.WAITING_LOG),
    )
}

data class RecentRideDemo(
    val provider: String,
    val area: String,
    val grossEgp: Double,
    val netEgp: Double,
    val demo: Boolean = true,
)

object CommandCenterDemoRides {
    val rides: List<RecentRideDemo> = listOf(
        RecentRideDemo("DiDi", "وسط البلد", 118.0, 91.0),
        RecentRideDemo("Uber", "المهندسين", 142.0, 113.0),
        RecentRideDemo("DiDi", "مدينة نصر", 96.0, 70.0),
    )
}

/** Where the day stands. Demo until the shift ledger feeds it. */
data class DayGoalDemo(
    val netSoFarEgp: Double = 236.0,
    val targetEgp: Double = 1200.0,
    val ridesLeft: Int = 8,
    val demo: Boolean = true,
) {
    val progress: Double
        get() = if (targetEgp <= 0.0) 0.0 else (netSoFarEgp / targetEgp).coerceIn(0.0, 1.0)
}

/**
 * The expected-net card's figures, reconciled on the card itself: gross minus fuel
 * minus the platform cut equals the net it shows. A card whose numbers do not add
 * up is the same lie as an invented number.
 */
data class ExpectedNetDemo(
    val grossEgp: Double = 521.0,
    val fuelEgp: Double = 243.0,
    val commissionPercent: Double = NetCalculator.DEFAULT_COMMISSION_PERCENT,
    val demo: Boolean = true,
) {
    val commissionEgp: Double get() = grossEgp * commissionPercent / 100.0
    val netEgp: Double get() = grossEgp - fuelEgp - commissionEgp
}

/** The badge text: a label with its separator, or just the word when there is no label. */
fun demoBadge(label: String): String = if (label.isBlank()) "توضيحي" else "$label · توضيحي"

data class DrivingHoursDemo(
    val hoursToday: Double = 3.4,
    val breakReminderArabic: String = "سقت ٣.٤ ساعة — خد استراحة قصيرة.",
    val demo: Boolean = true,
)
