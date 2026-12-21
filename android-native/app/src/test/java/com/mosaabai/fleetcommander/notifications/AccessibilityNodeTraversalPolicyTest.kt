package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityNodeTraversalPolicyTest {
    @Test
    fun neverQueuesMoreNodesThanTheGlobalTraversalBudget() {
        assertEquals(219, AccessibilityNodeTraversalPolicy.childrenToEnqueue(false, 10_000, 1, 0, 220))
        assertEquals(0, AccessibilityNodeTraversalPolicy.childrenToEnqueue(false, 10_000, 2, 218, 220))
    }

    @Test
    fun newlyAvailableCapacityCanBeUsedAsQueuedNodesAreVisited() {
        assertEquals(20, AccessibilityNodeTraversalPolicy.childrenToEnqueue(false, 100, 100, 100, 220))
    }

    @Test
    fun passwordSubtreesAndInvalidBudgetsAreNeverTraversed() {
        assertEquals(0, AccessibilityNodeTraversalPolicy.childrenToEnqueue(true, 12, 1, 0, 220))
        assertEquals(0, AccessibilityNodeTraversalPolicy.childrenToEnqueue(false, 12, -1, 0, 220))
        assertEquals(0, AccessibilityNodeTraversalPolicy.childrenToEnqueue(false, 12, 1, 0, 0))
    }
}
