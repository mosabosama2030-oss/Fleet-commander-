package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RideOfferNotificationTextPolicyTest {
    @Test
    fun clipsBeforeMaterializingTheSourceCharSequence() {
        val source = object : CharSequence {
            override val length: Int = 1_000_000
            override fun get(index: Int): Char = 'x'
            override fun subSequence(startIndex: Int, endIndex: Int): CharSequence {
                assertEquals(0, startIndex)
                assertTrue(endIndex <= RideOfferNotificationTextPolicy.MAX_TITLE_CHARS)
                return "x".repeat(endIndex - startIndex)
            }
            override fun toString(): String = throw AssertionError("unbounded toString must not be called")
        }
        assertEquals(
            "x".repeat(RideOfferNotificationTextPolicy.MAX_TITLE_CHARS),
            RideOfferNotificationTextPolicy.boundedText(source, RideOfferNotificationTextPolicy.MAX_TITLE_CHARS),
        )
    }

    @Test
    fun rejectsNullEmptyAndInvalidLimit() {
        assertNull(RideOfferNotificationTextPolicy.boundedText(null, 10))
        assertNull(RideOfferNotificationTextPolicy.boundedText("text", 0))
        assertNull(RideOfferNotificationTextPolicy.boundedText("", 10))
    }

    @Test
    fun boundsBodyPartsAndTotalBodyLength() {
        val body = RideOfferNotificationTextPolicy.joinBoundedBody(
            listOf("a".repeat(10_000)) + List(100) { "b".repeat(10_000) },
        )
        assertTrue(body.length <= RideOfferNotificationTextPolicy.MAX_BODY_CHARS)
        assertTrue(body.isNotEmpty())
    }

    @Test
    fun safelySkipsCharSequencesThatThrow() {
        val broken = object : CharSequence {
            override val length: Int get() = error("length unavailable")
            override fun get(index: Int): Char = error("index unavailable")
            override fun subSequence(startIndex: Int, endIndex: Int): CharSequence = error("slice unavailable")
        }
        assertNull(RideOfferNotificationTextPolicy.boundedText(broken, 100))
    }
}
