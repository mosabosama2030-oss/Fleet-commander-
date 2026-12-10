package com.mosaabai.fleetcommander.core

import java.util.UUID

data class ShiftSession(
    val id: String,
    val startedAtEpochMillis: Long,
    val endedAtEpochMillis: Long?,
    val accumulatedPauseMillis: Long,
    val pauseStartedAtEpochMillis: Long?,
    val lastTransitionAtEpochMillis: Long,
)

object ShiftSessionRules {
    const val MAX_SESSIONS = 500

    fun validate(session: ShiftSession) {
        val parsedId = try {
            UUID.fromString(session.id)
        } catch (_: IllegalArgumentException) {
            throw IllegalArgumentException("Shift ID must be a canonical UUID")
        }
        require(parsedId.toString() == session.id) { "Shift ID must be a canonical UUID" }
        require(session.startedAtEpochMillis >= 0L) { "Shift start cannot be negative" }
        require(session.accumulatedPauseMillis >= 0L) { "Accumulated pause cannot be negative" }
        require(session.lastTransitionAtEpochMillis >= session.startedAtEpochMillis) {
            "Shift transition cannot precede shift start"
        }

        val endedAt = session.endedAtEpochMillis
        if (endedAt != null) {
            require(endedAt >= session.startedAtEpochMillis) { "Shift end cannot precede shift start" }
            require(session.lastTransitionAtEpochMillis == endedAt) {
                "Last transition of an ended shift must equal its end time"
            }
            require(session.pauseStartedAtEpochMillis == null) {
                "An ended shift cannot remain paused"
            }
            require(session.accumulatedPauseMillis <= endedAt - session.startedAtEpochMillis) {
                "Paused time cannot exceed elapsed shift time"
            }
        } else {
            val pauseStarted = session.pauseStartedAtEpochMillis
            if (pauseStarted != null) {
                require(pauseStarted >= session.startedAtEpochMillis) {
                    "Pause cannot precede shift start"
                }
                require(session.lastTransitionAtEpochMillis == pauseStarted) {
                    "Last transition of a paused shift must equal its pause start"
                }
                require(session.accumulatedPauseMillis <= pauseStarted - session.startedAtEpochMillis) {
                    "Accumulated pauses cannot exceed time before the current pause"
                }
            } else {
                require(session.accumulatedPauseMillis <=
                    session.lastTransitionAtEpochMillis - session.startedAtEpochMillis
                ) { "Accumulated pauses cannot exceed elapsed time" }
            }
        }
    }

    fun validateAll(sessions: List<ShiftSession>) {
        require(sessions.size <= MAX_SESSIONS) { "Too many shift sessions" }
        val ids = HashSet<String>(sessions.size)
        var openCount = 0
        sessions.forEach { session ->
            validate(session)
            require(ids.add(session.id)) { "Duplicate shift ID" }
            if (session.endedAtEpochMillis == null) openCount += 1
        }
        require(openCount <= 1) { "Only one open shift is allowed" }
    }
}

object ShiftSessionPolicy {
    fun start(
        sessions: List<ShiftSession>,
        nowEpochMillis: Long,
        id: String = UUID.randomUUID().toString(),
    ): List<ShiftSession> {
        ShiftSessionRules.validateAll(sessions)
        require(nowEpochMillis >= 0L) { "Shift start time cannot be negative" }
        require(sessions.none { it.endedAtEpochMillis == null }) { "An open shift already exists" }
        val lastEnd = sessions.mapNotNull { it.endedAtEpochMillis }.maxOrNull()
        require(lastEnd == null || nowEpochMillis >= lastEnd) {
            "New shift cannot precede the previous shift end"
        }

        val session = ShiftSession(
            id = id,
            startedAtEpochMillis = nowEpochMillis,
            endedAtEpochMillis = null,
            accumulatedPauseMillis = 0L,
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = nowEpochMillis,
        )
        ShiftSessionRules.validate(session)
        val result = sessions + session
        ShiftSessionRules.validateAll(result)
        return result
    }

    fun pause(
        sessions: List<ShiftSession>,
        shiftId: String,
        nowEpochMillis: Long,
    ): List<ShiftSession> = updateOpen(sessions, shiftId) { session ->
        require(session.endedAtEpochMillis == null) { "Ended shift cannot be paused" }
        require(session.pauseStartedAtEpochMillis == null) { "Shift is already paused" }
        require(nowEpochMillis >= session.lastTransitionAtEpochMillis) {
            "Pause time cannot precede the previous transition"
        }
        session.copy(
            pauseStartedAtEpochMillis = nowEpochMillis,
            lastTransitionAtEpochMillis = nowEpochMillis,
        )
    }

    fun resume(
        sessions: List<ShiftSession>,
        shiftId: String,
        nowEpochMillis: Long,
    ): List<ShiftSession> = updateOpen(sessions, shiftId) { session ->
        val pauseStarted = session.pauseStartedAtEpochMillis
            ?: throw IllegalArgumentException("Shift is not paused")
        require(nowEpochMillis >= pauseStarted) { "Resume cannot precede pause" }
        session.copy(
            accumulatedPauseMillis = Math.addExact(
                session.accumulatedPauseMillis,
                nowEpochMillis - pauseStarted,
            ),
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = nowEpochMillis,
        )
    }

    fun end(
        sessions: List<ShiftSession>,
        shiftId: String,
        nowEpochMillis: Long,
    ): List<ShiftSession> = updateOpen(sessions, shiftId) { session ->
        require(nowEpochMillis >= session.lastTransitionAtEpochMillis) {
            "Shift end cannot precede the previous transition"
        }
        val finalPause = session.pauseStartedAtEpochMillis?.let { nowEpochMillis - it } ?: 0L
        session.copy(
            endedAtEpochMillis = nowEpochMillis,
            accumulatedPauseMillis = Math.addExact(session.accumulatedPauseMillis, finalPause),
            pauseStartedAtEpochMillis = null,
            lastTransitionAtEpochMillis = nowEpochMillis,
        )
    }

    fun wallClockElapsedMillis(session: ShiftSession, nowEpochMillis: Long): Long {
        ShiftSessionRules.validate(session)
        val end = session.endedAtEpochMillis
            ?: maxOf(nowEpochMillis, session.lastTransitionAtEpochMillis)
        return (end - session.startedAtEpochMillis).coerceAtLeast(0L)
    }

    fun activeElapsedMillis(session: ShiftSession, nowEpochMillis: Long): Long {
        val wallClock = wallClockElapsedMillis(session, nowEpochMillis)
        val effectiveNow = session.endedAtEpochMillis
            ?: maxOf(nowEpochMillis, session.lastTransitionAtEpochMillis)
        val currentPause = session.pauseStartedAtEpochMillis?.let { pauseStart ->
            (effectiveNow - pauseStart).coerceAtLeast(0L)
        } ?: 0L
        return (wallClock - session.accumulatedPauseMillis - currentPause).coerceAtLeast(0L)
    }

    private fun updateOpen(
        sessions: List<ShiftSession>,
        shiftId: String,
        transform: (ShiftSession) -> ShiftSession,
    ): List<ShiftSession> {
        ShiftSessionRules.validateAll(sessions)
        val index = sessions.indexOfFirst { it.id == shiftId }
        require(index >= 0) { "Shift does not exist" }
        val current = sessions[index]
        require(current.endedAtEpochMillis == null) { "Shift is already ended" }
        val updated = transform(current)
        ShiftSessionRules.validate(updated)
        return sessions.toMutableList().also { it[index] = updated }
            .sortedWith(compareBy<ShiftSession> { it.startedAtEpochMillis }.thenBy { it.id })
            .also(ShiftSessionRules::validateAll)
    }
}
