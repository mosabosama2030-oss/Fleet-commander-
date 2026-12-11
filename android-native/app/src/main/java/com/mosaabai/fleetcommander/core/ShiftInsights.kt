package com.mosaabai.fleetcommander.core

data class ShiftInsights(
    val shiftCount: Int,
    val openShiftCount: Int,
    val completedShiftCount: Int,
    val totalWallClockMillis: Long,
    val totalActiveMillis: Long,
    val totalPausedMillis: Long,
    val averageCompletedActiveMillis: Long?,
    val newestFirst: List<ShiftSession>,
)

object ShiftInsightsPolicy {
    fun summarize(
        sessions: List<ShiftSession>,
        nowEpochMillis: Long,
    ): ShiftInsights {
        ShiftSessionRules.validateAll(sessions)

        var totalWall = 0L
        var totalActive = 0L
        var completedCount = 0
        var completedActive = 0L
        var openCount = 0

        sessions.forEach { session ->
            val wall = ShiftSessionPolicy.wallClockElapsedMillis(session, nowEpochMillis)
            val active = ShiftSessionPolicy.activeElapsedMillis(session, nowEpochMillis)
            totalWall = Math.addExact(totalWall, wall)
            totalActive = Math.addExact(totalActive, active)

            if (session.endedAtEpochMillis == null) {
                openCount += 1
            } else {
                completedCount += 1
                completedActive = Math.addExact(completedActive, active)
            }
        }

        require(totalActive <= totalWall) { "Active time cannot exceed elapsed time" }
        return ShiftInsights(
            shiftCount = sessions.size,
            openShiftCount = openCount,
            completedShiftCount = completedCount,
            totalWallClockMillis = totalWall,
            totalActiveMillis = totalActive,
            totalPausedMillis = totalWall - totalActive,
            averageCompletedActiveMillis = completedActive
                .takeIf { completedCount > 0 }
                ?.div(completedCount.toLong()),
            newestFirst = sessions.sortedWith(
                compareByDescending<ShiftSession> { it.startedAtEpochMillis }
                    .thenByDescending { it.id },
            ),
        )
    }
}
