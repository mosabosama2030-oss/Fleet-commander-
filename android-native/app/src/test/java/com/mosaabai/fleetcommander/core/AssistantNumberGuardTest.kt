package com.mosaabai.fleetcommander.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class AssistantNumberGuardTest {
    private val facts = "صافي فعلي 1250.50 جنيه؛ مسافة مسجلة 84.5 كم؛ متوسط الصافي 140.00 جنيه/ساعة"

    @Test
    fun figuresPresentInTheFactsAreNotFlagged() {
        val reply = "صافيك 1250.50 جنيه على 84.5 كم، يعني 140 جنيه في الساعة."
        assertTrue(AssistantNumberGuard.unverifiedFigures(reply, facts, "").isEmpty())
        assertEquals(reply, AssistantNumberGuard.annotate(reply, facts, ""))
    }

    @Test
    fun anInventedFigureIsReportedAndTheReplyIsKept() {
        val reply = "هتكسب 900 جنيه لو كملت."
        val annotated = AssistantNumberGuard.annotate(reply, facts, "اعمل ايه؟")

        assertEquals(listOf(900.0), AssistantNumberGuard.unverifiedFigures(reply, facts, "اعمل ايه؟"))
        assertTrue(annotated.startsWith(reply))
        assertTrue(annotated.contains("900"))
        assertTrue(annotated.contains("تنبيه"))
    }

    @Test
    fun figuresTheCaptainTypedAreNotFlagged() {
        val reply = "لو الأجرة 120 جنيه والمسافة 8 كم فالصافي أقل من هدفك."
        assertTrue(AssistantNumberGuard.unverifiedFigures(reply, "", "الأجرة 120 جنيه والمسافة 8 كم").isEmpty())
    }

    @Test
    fun arabicDigitsAndThousandsSeparatorsCompareEqual() {
        assertTrue(AssistantNumberGuard.unverifiedFigures("صافيك ١٬٢٥٠٫٥٠ جنيه", facts, "").isEmpty())
        assertTrue(AssistantNumberGuard.unverifiedFigures("صافيك 1,250.50 جنيه", facts, "").isEmpty())
        assertTrue(AssistantNumberGuard.unverifiedFigures("صافيك 1250.5 جنيه", facts, "").isEmpty())
    }

    @Test
    fun ordinaryRoundingIsAcceptedButADifferentNumberIsNot() {
        assertTrue(AssistantNumberGuard.unverifiedFigures("حوالي 1251 جنيه", facts, "").isEmpty())
        assertEquals(listOf(1300.0), AssistantNumberGuard.unverifiedFigures("حوالي 1300 جنيه", facts, ""))
        assertEquals(listOf(85.6), AssistantNumberGuard.unverifiedFigures("مسافتك 85.6 كم", facts, ""))
    }

    @Test
    fun numbersWithoutAMoneyDistanceOrTimeUnitAreIgnored() {
        assertTrue(AssistantNumberGuard.figuresIn("في 3 خطوات، والخيار رقم 77، وبروتوكول 2").isEmpty())
    }

    @Test
    fun aCurrencyWrittenBeforeTheNumberIsAlsoChecked() {
        assertEquals(listOf(500.0), AssistantNumberGuard.unverifiedFigures("المبلغ جنيه 500", facts, ""))
        assertEquals(listOf(500.0), AssistantNumberGuard.unverifiedFigures("المبلغ EGP 500", facts, ""))
    }

    @Test
    fun theListIsCappedAndDuplicatesAreCollapsed() {
        val reply = (1..9).joinToString(" ") { "${it * 111} جنيه" } + " 111 جنيه"
        val annotated = AssistantNumberGuard.annotate(reply, "", "")

        assertTrue(annotated.contains("وغيرها"))
        assertEquals(9, AssistantNumberGuard.unverifiedFigures(reply, "", "").size)
        assertFalse(annotated.substringAfter("تنبيه").contains("999"))
    }

    @Test
    fun withNoFactsAtAllAnyFigureIsReported() {
        assertEquals(listOf(40.0), AssistantNumberGuard.unverifiedFigures("لازم تدخل 40 جنيه", "", ""))
    }

    @Test
    fun randomFigureMatchingAndMismatching() {
        val random = java.util.Random(20261222L)
        repeat(2_000) { case ->
            val known = random.nextInt(2_000_000) / 100.0 + 1.0
            val source = String.format(Locale.US, "صافي %.2f جنيه", known)
            val same = String.format(Locale.US, "هو %.2f جنيه", known)
            val different = String.format(Locale.US, "هو %.2f جنيه", known * 1.02 + 1.0)

            assertTrue("case $case same", AssistantNumberGuard.unverifiedFigures(same, source, "").isEmpty())
            assertEquals("case $case different", 1, AssistantNumberGuard.unverifiedFigures(different, source, "").size)
        }
    }
}
