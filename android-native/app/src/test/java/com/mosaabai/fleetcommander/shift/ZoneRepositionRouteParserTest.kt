package com.mosaabai.fleetcommander.shift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneRepositionRouteParserTest {
    @Test
    fun parsesMultipleFreshRouteRows() {
        val result = ZoneRepositionRouteParser.parse(
            "h3:target-a|3.2|11\nh3:target-b|5.5|18",
            observedAtEpochMillis = 1_000L,
        )
        assertTrue(result.isValid)
        assertEquals(2, result.routes.size)
        assertEquals("h3:target-a", result.routes[0].zoneId)
        assertEquals(3.2, result.routes[0].travelDistanceKm!!, 0.0001)
        assertEquals(1_000L, result.routes[1].observedAtEpochMillis)
    }

    @Test
    fun rejectsMalformedDuplicateAndInvalidRouteRows() {
        assertFalse(ZoneRepositionRouteParser.parse("zone-a|3", 1_000L).isValid)
        assertFalse(ZoneRepositionRouteParser.parse("zone-a|3|10\nzone-a|4|12", 1_000L).isValid)
        assertFalse(ZoneRepositionRouteParser.parse("zone-a|NaN|10", 1_000L).isValid)
        assertFalse(ZoneRepositionRouteParser.parse("zone-a|-1|10", 1_000L).isValid)
        assertFalse(ZoneRepositionRouteParser.parse("bad zone|2|10", 1_000L).isValid)
        assertFalse(ZoneRepositionRouteParser.parse("zone-a|2|10", -1L).isValid)
    }

    @Test
    fun enforcesMaximumDestinationCount() {
        val rows = (1..13).joinToString("\n") { "zone-\$it|1|3" }
        val result = ZoneRepositionRouteParser.parse(rows, 1_000L)
        assertFalse(result.isValid)
        assertTrue(result.error!!.contains("12"))
    }
}
