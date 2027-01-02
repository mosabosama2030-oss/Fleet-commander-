package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The surge reader against the screens the driver actually sees: DiDi's map with
 * its orange hexagons and `1.3 ~ 1.6x` label, and the screens around it that carry
 * numbers which must never be mistaken for a multiplier (fares, per-kilometer
 * rates, commissions, ratings, bonus counters).
 */
class SurgeContextReaderTest {

    private val now = 1_767_300_000_000L

    // ------------------------------------------------------------- multipliers

    @Test
    fun readsTheDidiLegendRange() {
        val reading = SurgeContextReader.readText(didiMapScreen(), now)

        assertEquals(1.3, reading.multiplierMin!!, 0.0001)
        assertEquals(1.6, reading.multiplierMax!!, 0.0001)
        assertTrue(reading.hasMultiplier)
        assertTrue(reading.isSurgeActive)
        assertTrue(reading.isRange)
        assertNull(reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.MULTIPLIER_LABEL, reading.source)
    }

    @Test
    fun readsArabicIndicDigitsAndTheArabicDecimalSeparator() {
        val reading = SurgeContextReader.readText("سيرج ١٫٣ ~ ١٫٦×", now)

        assertEquals(1.3, reading.multiplierMin!!, 0.0001)
        assertEquals(1.6, reading.multiplierMax!!, 0.0001)
    }

    @Test
    fun readsASingleMultiplierInEitherPosition() {
        assertEquals(1.4, SurgeContextReader.readText("×1.4", now).multiplierMin!!, 0.0001)
        assertEquals(1.4, SurgeContextReader.readText("1.4x", now).multiplierMin!!, 0.0001)
        assertEquals(1.5, SurgeContextReader.readText("سيرج 1.5x", now).multiplierMin!!, 0.0001)
        assertEquals(1.2, SurgeContextReader.readText("1.2 ضعف", now).multiplierMin!!, 0.0001)
    }

    @Test
    fun readsARangeWrittenWithAHyphen() {
        val reading = SurgeContextReader.readText("1.3 - 1.6 x", now)

        assertEquals(1.3, reading.multiplierMin!!, 0.0001)
        assertEquals(1.6, reading.multiplierMax!!, 0.0001)
    }

    @Test
    fun aMultiplierOfOneIsNotSurge() {
        val reading = SurgeContextReader.readText("1.0x", now)

        assertTrue(reading.hasMultiplier)
        assertFalse(reading.isSurgeActive)
    }

    @Test
    fun ignoresFaresRatingsAndTripLegs() {
        val screen = """
            76.20 ج.م.
            شامل رسوم الخدمة
            4.88
            3 د (240 م)
            10 د (4.6 كم)
            نقدًا
        """.trimIndent()

        val reading = SurgeContextReader.readText(screen, now)

        assertNull(reading.multiplierMin)
        assertEquals(SurgeEvidenceSource.NONE, reading.source)
        assertNull(reading.insideSurgeZone)
    }

    @Test
    fun ignoresCommissionAndThePerKilometerRate() {
        val screen = """
            100.16 ج.م.
            7.70 ج.م/كم تقريبًا
            عمولة 8.00%
            صافي رسوم الخدمة
        """.trimIndent()

        assertNull(SurgeContextReader.readText(screen, now).multiplierMin)
    }

    @Test
    fun rejectsNumbersOutsideThePlausibleMultiplierRange() {
        assertNull(SurgeContextReader.readText("12x", now).multiplierMin)
        assertNull(SurgeContextReader.readText("0.5x", now).multiplierMin)
    }

    @Test
    fun doesNotReadTheXInAProductNameAsAMultiplier() {
        assertNull(SurgeContextReader.readText("UberX Saver 100.16 ج.م.", now).multiplierMin)
    }

    // ---------------------------------------------------------------- banners

    @Test
    fun readsAnExplicitInZoneLine() {
        val reading = SurgeContextReader.readText("أنت داخل منطقة سيرج · 1.4x", now)

        assertEquals(true, reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.IN_ZONE_INDICATOR, reading.source)
        assertEquals(1.4, reading.multiplierMin!!, 0.0001)
    }

    @Test
    fun readsAnExplicitNoSurgeLine() {
        val reading = SurgeContextReader.readText("لا يوجد سيرج في منطقتك", now)

        assertEquals(false, reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.OUT_OF_ZONE_INDICATOR, reading.source)
        assertFalse(reading.isSurgeActive)
    }

    @Test
    fun theUberBoostScreenIsNotSurge() {
        val screen = """
            مناطق زيادة الأرباح
            52 ج.م/ساعة القاهرة 8 ص - 11 ص
            44 ج.م/ساعة مدينة العبور 11 ص - 1 م
            +Boost · 22 فرصة متاحة
        """.trimIndent()

        val reading = SurgeContextReader.readText(screen, now)

        assertNull(reading.multiplierMin)
        assertNull(reading.insideSurgeZone)
    }

    @Test
    fun theWasalnyBonusScreenIsNotSurge() {
        val screen = """
            بونص لحد 67 ج.م على 9 مشاوير (فاضل 1)
            بونص لحد 105 ج.م على 10 مشاوير (فاضل 2)
            من 8 لـ 16 ج.م
        """.trimIndent()

        assertNull(SurgeContextReader.readText(screen, now).multiplierMin)
    }

    // --------------------------------------------------------------- geometry

    @Test
    fun aMarkerInsideASurgeAreaIsInside() {
        val tree = mapTree(
            marker = rect(290, 490, 310, 510),
            zones = listOf("1.4x" to rect(200, 400, 400, 600)),
        )

        val reading = SurgeContextReader.read(tree, now)

        assertEquals(true, reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.ZONE_GEOMETRY, reading.source)
        assertEquals(1.4, reading.multiplierMin!!, 0.0001)
        assertEquals("1.4x", reading.evidence)
    }

    @Test
    fun aMarkerOutsideEverySurgeAreaIsOutside() {
        val tree = mapTree(
            marker = rect(700, 700, 720, 720),
            zones = listOf("1.4x" to rect(200, 400, 400, 600)),
        )

        val reading = SurgeContextReader.read(tree, now)

        assertEquals(false, reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.ZONE_GEOMETRY, reading.source)
        // The visible multiplier is still context, even when he stands outside it.
        assertEquals(1.4, reading.multiplierMin!!, 0.0001)
    }

    @Test
    fun aMarkerInTheCornerOfTheBoxStaysUnknown() {
        // Inside the reported box but far outside the hexagon it stands for.
        val tree = mapTree(
            marker = rect(380, 580, 400, 600),
            zones = listOf("1.6x" to rect(200, 400, 400, 600)),
        )

        val reading = SurgeContextReader.read(tree, now)

        assertNull(reading.insideSurgeZone)
        assertEquals(1.6, reading.multiplierMin!!, 0.0001)
    }

    @Test
    fun withoutAMarkerThePositionStaysUnknown() {
        val tree = ScreenNode(
            className = "android.widget.FrameLayout",
            children = listOf(
                ScreenNode(text = "1.3 ~ 1.6x", bounds = rect(100, 1200, 400, 1280)),
            ),
        )

        val reading = SurgeContextReader.read(tree, now)

        assertNull(reading.insideSurgeZone)
        assertEquals(1.3, reading.multiplierMin!!, 0.0001)
        assertEquals(1.6, reading.multiplierMax!!, 0.0001)
    }

    @Test
    fun theRecenterButtonIsNotTheDriverMarker() {
        // "موقعي" on its own is the recenter button on most map screens.
        val tree = ScreenNode(
            children = listOf(
                ScreenNode(text = "1.6x", bounds = rect(200, 400, 400, 600)),
                ScreenNode(
                    contentDescription = "موقعي",
                    className = "android.widget.ImageButton",
                    bounds = rect(290, 490, 310, 510),
                ),
            ),
        )

        assertNull(SurgeContextReader.read(tree, now).insideSurgeZone)
    }

    @Test
    fun picksTheAreaTheMarkerStandsIn() {
        val tree = mapTree(
            marker = rect(890, 490, 910, 510),
            zones = listOf(
                "1.3x" to rect(200, 400, 400, 600),
                "1.6x" to rect(800, 400, 1000, 600),
            ),
        )

        val reading = SurgeContextReader.read(tree, now)

        assertEquals(true, reading.insideSurgeZone)
        assertEquals(1.6, reading.multiplierMin!!, 0.0001)
        assertNull(reading.multiplierMax)
    }

    // ------------------------------------------------------------- robustness

    @Test
    fun anEmptyTreeIsAnHonestNoReading() {
        val reading = SurgeContextReader.read(null, now)

        assertNull(reading.multiplierMin)
        assertNull(reading.insideSurgeZone)
        assertEquals(SurgeEvidenceSource.NONE, reading.source)
        assertTrue(reading.evidence.isNotBlank())
        assertEquals(now, reading.observedAtEpochMillis)
    }

    @Test
    fun theEvidenceCarriesTheLabelOnly() {
        val screen = """
            الخريطة
            1.3 ~ 1.6x
            23 شارع الجيش، العباسية، القاهرة، مصر
            جارٍ البحث عن طلب...
        """.trimIndent()

        val reading = SurgeContextReader.readText(screen, now)

        assertTrue(reading.evidence.length <= SurgeContextReader.MAX_EVIDENCE_CHARS)
        assertTrue(reading.evidence.contains("1.3"))
        assertFalse(reading.evidence.contains("العباسية"))
    }

    @Test
    fun aHugeTreeIsWalkedOnlyUpToItsCap() {
        val children = (0 until 900).map { index ->
            ScreenNode(text = "عرض $index", bounds = rect(0, index, 100, index + 10))
        }
        val tree = ScreenNode(className = "android.widget.FrameLayout", children = children)

        val reading = SurgeContextReader.read(tree, now)

        assertNull(reading.multiplierMin)
        assertNotNull(reading.evidence)
    }

    @Test
    fun aDeepTreeIsWalkedWithoutRecursion() {
        var node = ScreenNode(text = "1.5x", bounds = rect(200, 400, 400, 600))
        repeat(300) {
            node = ScreenNode(className = "android.view.ViewGroup", children = listOf(node))
        }

        assertEquals(1.5, SurgeContextReader.read(node, now).multiplierMin!!, 0.0001)

        // Past the node cap the walk stops on purpose: no crash, and no invented reading.
        var deeper = ScreenNode(text = "1.5x")
        repeat(5_000) {
            deeper = ScreenNode(className = "android.view.ViewGroup", children = listOf(deeper))
        }
        assertNull(SurgeContextReader.read(deeper, now).multiplierMin)
    }

    // ----------------------------------------------------------------- helpers

    private fun rect(left: Int, top: Int, right: Int, bottom: Int) =
        ScreenBounds(left, top, right, bottom)

    private fun mapTree(marker: ScreenBounds, zones: List<Pair<String, ScreenBounds>>): ScreenNode =
        ScreenNode(
            className = "android.widget.FrameLayout",
            children = buildList {
                add(ScreenNode(text = "جارٍ البحث...", bounds = rect(0, 0, 1080, 80)))
                zones.forEach { (label, bounds) -> add(ScreenNode(text = label, bounds = bounds)) }
                add(
                    ScreenNode(
                        contentDescription = "أنت هنا",
                        className = "android.view.View",
                        bounds = marker,
                    ),
                )
            },
        )

    private fun didiMapScreen(): String = """
        الخريطة
        جارٍ البحث عن طلب...
        1.3 ~ 1.6x
        الكلابات · الزيتون · المطرية
        الطلبات المتاحة 12
    """.trimIndent()
}
