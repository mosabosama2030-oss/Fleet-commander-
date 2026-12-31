package com.mosaabai.fleetcommander.intelligence

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The brief is the only text a language model will see, so its exact shape is
 * pinned here: one known shift, one empty shift, one mixed run, and the budget.
 *
 * The exact-text tests read one family (sensing) on purpose. The composer takes a
 * signal list, not a family, so pinning the whole registry would make this suite
 * fail every time a new family lands - which is what happened when L2 arrived.
 * The registry-wide behaviour is covered by [theWholeRegistryStillFitsTheBudget].
 */
class IntelligenceBriefTest {
    private val now = 1_000_000L

    private fun snapshot(
        nets: List<Double> = listOf(100.0, 120.0, 80.0, 140.0),
        zones: List<String?> = listOf("nasr-city", "nasr-city", "maadi", "airport"),
    ): IntelligenceSnapshot {
        val trips = nets.mapIndexed { index, net ->
            IntelligenceTrip(
                id = "trip-$index",
                recordedAtEpochMillis = now - 600_000L + index * 60_000L,
                netEgp = net,
                kilometers = 10.0,
                zoneId = zones.getOrNull(index),
            )
        }
        return IntelligenceSnapshot(
            nowEpochMillis = now,
            trips = trips,
            shift = IntelligenceShiftBounds(
                targetNetEgp = 1_000.0,
                remainingMinutes = 180.0,
                fuelBudgetEgp = 300.0,
                fuelSpentEgp = 120.0,
                minimumNetPerKilometerEgp = 10.0,
                minimumNetPerHourEgp = 140.0,
            ),
            lastActivityAtEpochMillis = now - 600_000L,
        )
    }

    private val knownBriefLines = listOf(
        "الهدف: 1000 ج.م • متبقٍ 180 دقيقة",
        "وقود متبقٍ: 180 ج.م",
        "المتوسط الأسي: EMA 112 جنيه",
        "المتوسط البسيط: SMA 110 جنيه",
        "المتوسط الموزون: WMA 114 جنيه",
        "مرشح كالمان — تنعيم الإيقاع: إيقاع منقّح 108 جنيه/رحلة",
        "مرشح الوسيط: وسيط 120 جنيه",
        "كشف الشذوذ بالربيعيات: شاذة 0 من 4",
        "الدرجة المعيارية: Z = 1.34",
        "كشف تغيّر الإيقاع: صعود 30 • هبوط 0",
        "إنتروبيا الطلب: إنتروبيا 1.50 بت",
        "حداثة الإشارة: آخر نشاط قبل 10 دقيقة",
    )

    @Test
    fun buildsTheExactBriefForAKnownShift() {
        val snapshot = snapshot()
        val brief = IntelligenceBriefComposer.compose(
            IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.SENSING),
            snapshot,
        )

        assertEquals("إيقاع متوسط", brief.stateArabic)
        assertEquals("البريف: إيقاع متوسط (61٪) • نشط 10 من 10", brief.headerArabic)
        assertEquals(knownBriefLines, brief.lines)
        assertEquals(10, brief.activeCount)
        assertEquals(0, brief.missingCount)
        assertEquals(0, brief.invalidCount)
        assertTrue(brief.fitsBudget)

        val expected = "البريف: إيقاع متوسط (61٪) • نشط 10 من 10\n" + knownBriefLines.joinToString("\n")
        assertEquals(expected, brief.textArabic)
        assertEquals(expected.length, brief.characterCount)
        assertTrue("brief must stay small enough for a small model", brief.characterCount < 700)
    }

    @Test
    fun everyNumberInTheBriefComesFromASignalOrTheShiftBounds() {
        val snapshot = snapshot()
        val signals = IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.SENSING)
        val brief = IntelligenceBriefComposer.compose(signals, snapshot)

        val signalValues = signals.mapNotNull { it.valueArabic.takeIf { _ -> it.status == AlgorithmRunStatus.ACTIVE } }
        brief.lines.drop(2).forEach { line ->
            val value = line.substringAfter(": ")
            assertTrue("line without a signal value: $line", signalValues.contains(value))
        }
        // The two context lines are the driver's own configured numbers.
        assertEquals("الهدف: 1000 ج.م • متبقٍ 180 دقيقة", brief.lines[0])
        assertEquals("وقود متبقٍ: 180 ج.م", brief.lines[1])
    }

    @Test
    fun anEmptyShiftSaysItIsWaitingInsteadOfInventingNumbers() {
        val empty = IntelligenceSnapshot(nowEpochMillis = now)
        val brief = IntelligenceBriefComposer.compose(
            IntelligenceRegistry.runAll(empty, IntelligenceFamily.SENSING),
            empty,
        )

        assertEquals(IntelligenceBriefComposer.STATE_WAITING, brief.stateArabic)
        assertEquals("البريف: بانتظار بيانات • نشط 0 من 10", brief.headerArabic)
        assertEquals(listOf("غائب: 10 من الإشارات — بانتظار بيانات"), brief.lines)
        assertEquals(
            "البريف: بانتظار بيانات • نشط 0 من 10\nغائب: 10 من الإشارات — بانتظار بيانات",
            brief.textArabic,
        )
        assertEquals(0, brief.activeCount)
        assertEquals(10, brief.missingCount)
    }

    @Test
    fun allNeedsDataWithoutAnyShiftBoundsProducesNoNumbersAtAll() {
        val empty = IntelligenceSnapshot(nowEpochMillis = now)
        val signals = IntelligenceRegistry.runAll(empty)
        assertTrue(signals.all { it.status == AlgorithmRunStatus.NEEDS_DATA })

        val brief = IntelligenceBriefComposer.compose(signals, empty)
        assertFalse(brief.textArabic.contains("ج.م"))
        assertFalse(brief.textArabic.contains("جنيه"))
        assertEquals(0, brief.activeCount)
    }

    @Test
    fun aMixedRunCountsWhatIsMissingBesideWhatIsLive() {
        // Two trips are enough for Kalman but not for the moving averages.
        val twoTrips = snapshot(nets = listOf(100.0, 120.0), zones = listOf("nasr-city", "nasr-city"))
        val signals = IntelligenceRegistry.runAll(twoTrips, IntelligenceFamily.SENSING)
        val brief = IntelligenceBriefComposer.compose(signals, twoTrips)

        assertTrue(brief.activeCount in 1..9)
        assertEquals(signals.count { it.status == AlgorithmRunStatus.NEEDS_DATA }, brief.missingCount)
        assertTrue(brief.lines.last().startsWith("غائب: "))
        assertTrue(brief.lines.last().endsWith(" من الإشارات — بانتظار بيانات"))
    }

    @Test
    fun theLineBudgetCapsHowMuchASmallModelSees() {
        val snapshot = snapshot()
        val brief = IntelligenceBriefComposer.compose(
            IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.SENSING),
            snapshot,
            maxLines = 3,
        )
        assertEquals(2 + 3, brief.lines.size)
    }

    @Test
    fun theCharacterBudgetTruncatesInsteadOfOverflowing() {
        val snapshot = snapshot()
        val brief = IntelligenceBriefComposer.compose(
            IntelligenceRegistry.runAll(snapshot, IntelligenceFamily.SENSING),
            snapshot,
            maxCharacters = 120,
        )
        assertTrue(brief.fitsBudget)
        assertTrue(brief.characterCount <= 120)
        assertTrue(brief.lines.size < knownBriefLines.size)
        assertTrue(brief.textArabic.startsWith("البريف: "))
    }

    @Test
    fun stateFollowsTheAverageOfTheLiveSignals() {
        val strong = IntelligenceBriefComposer.compose(
            listOf(
                AlgorithmSignal(
                    algorithmId = "a", arabicName = "أ", englishName = "A",
                    family = IntelligenceFamily.SENSING, status = AlgorithmRunStatus.ACTIVE,
                    score = 90.0, valueArabic = "90", confidencePercent = 50.0,
                    evidenceCount = 5, missingInputs = emptyList(),
                    inputArabic = "مدخل", explainArabic = "شرح",
                ),
            ),
            IntelligenceSnapshot(nowEpochMillis = now),
        )
        assertEquals(IntelligenceBriefComposer.STATE_STRONG, strong.stateArabic)

        val weak = IntelligenceBriefComposer.compose(
            listOf(
                AlgorithmSignal(
                    algorithmId = "a", arabicName = "أ", englishName = "A",
                    family = IntelligenceFamily.SENSING, status = AlgorithmRunStatus.ACTIVE,
                    score = 20.0, valueArabic = "20", confidencePercent = 50.0,
                    evidenceCount = 5, missingInputs = emptyList(),
                    inputArabic = "مدخل", explainArabic = "شرح",
                ),
            ),
            IntelligenceSnapshot(nowEpochMillis = now),
        )
        assertEquals(IntelligenceBriefComposer.STATE_WEAK, weak.stateArabic)
    }

    @Test
    fun theWholeRegistryStillFitsTheBudget() {
        val snapshot = snapshot()
        val signals = IntelligenceRegistry.runAll(snapshot)
        val brief = IntelligenceBriefComposer.compose(signals, snapshot)

        assertEquals(
            "every registered algorithm is accounted for",
            signals.size,
            brief.activeCount + brief.missingCount + brief.invalidCount,
        )
        assertTrue(brief.fitsBudget)
        assertTrue(brief.characterCount <= IntelligenceBriefComposer.DEFAULT_MAX_CHARACTERS)
        assertTrue(brief.lines.size <= 2 + IntelligenceBriefComposer.DEFAULT_MAX_LINES + 1)
        assertTrue(brief.headerArabic.endsWith(" • نشط " + brief.activeCount + " من " + signals.size))
    }

    @Test
    fun theComposerReadsAnyFamilyWithoutKnowingThem() {
        val custom = AlgorithmSignal(
            algorithmId = "future-algo", arabicName = "خوارزمية مستقبلية", englishName = "Future",
            family = IntelligenceFamily.META, status = AlgorithmRunStatus.ACTIVE,
            score = 70.0, valueArabic = "قيمة 7", confidencePercent = 40.0,
            evidenceCount = 3, missingInputs = emptyList(),
            inputArabic = "مدخل", explainArabic = "شرح",
        )
        val brief = IntelligenceBriefComposer.compose(listOf(custom), IntelligenceSnapshot(nowEpochMillis = now))
        assertEquals(listOf("خوارزمية مستقبلية: قيمة 7"), brief.lines)
        assertEquals(1, brief.activeCount)
        assertEquals("البريف: إيقاع قوي (70٪) • نشط 1 من 1", brief.headerArabic)
    }
}
