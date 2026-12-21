package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Test

class AccessibilityNodeTraversalPolicyTest {
    @Test
    fun neverQueuesMoreNodesThanTheGlobalTraversalBudget() {
        assertEquals(
            219,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = false,
                childCount = 10_000,
                visitedCount = 1,
                queuedCount = 0,
                maximumNodes = 220,
            ),
        )
        assertEquals(
            0,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = false,
                childCount = 10_000,
                visitedCount = 2,
                queuedCount = 218,
                maximumNodes = 220,
            ),
        )
    }

    @Test
    fun newlyAvailableCapacityCanBeUsedAsQueuedNodesAreVisited() {
        assertEquals(
            20,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = false,
                childCount = 100,
                visitedCount = 100,
                queuedCount = 100,
                maximumNodes = 220,
            ),
        )
    }

    @Test
    fun passwordSubtreesAndInvalidBudgetsAreNeverTraversed() {
        assertEquals(
            0,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = true,
                childCount = 12,
                visitedCount = 1,
                queuedCount = 0,
                maximumNodes = 220,
            ),
        )
        assertEquals(
            0,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = false,
                childCount = 12,
                visitedCount = -1,
                queuedCount = 0,
                maximumNodes = 220,
            ),
        )
        assertEquals(
            0,
            AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                isPasswordNode = false,
                childCount = 12,
                visitedCount = 1,
                queuedCount = 0,
                maximumNodes = 0,
            ),
        )
    }
}
