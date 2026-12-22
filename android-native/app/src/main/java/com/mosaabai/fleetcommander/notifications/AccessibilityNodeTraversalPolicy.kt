package com.mosaabai.fleetcommander.notifications

/** Enforces a hard upper bound on queued Accessibility nodes before traversal. */
internal object AccessibilityNodeTraversalPolicy {
    fun childrenToEnqueue(
        isPasswordNode: Boolean,
        childCount: Int,
        visitedCount: Int,
        queuedCount: Int,
        maximumNodes: Int,
    ): Int {
        if (isPasswordNode || childCount <= 0 || maximumNodes <= 0) return 0
        if (visitedCount < 0 || queuedCount < 0) return 0

        val remainingCapacity = maximumNodes - visitedCount - queuedCount
        if (remainingCapacity <= 0) return 0
        return minOf(childCount, remainingCapacity)
    }
}
