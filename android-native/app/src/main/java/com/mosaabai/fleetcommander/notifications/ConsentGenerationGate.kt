package com.mosaabai.fleetcommander.notifications

import java.util.UUID

/**
 * In-memory identity for one explicit consent grant.
 *
 * The owning consent object serializes all access with its process-wide consent lock.
 * A new random generation is assigned after every successful grant or revoke so an
 * asynchronous snapshot from an earlier grant can never match a later grant.
 */
internal class ConsentGenerationGate {
    private var generation: String = UUID.randomUUID().toString()

    fun current(): String = generation

    fun rotate(): String {
        generation = UUID.randomUUID().toString()
        return generation
    }

    /** Do not invalidate queued work unless the preference write actually committed. */
    fun rotateAfterSuccessfulCommit(commitSucceeded: Boolean): String? =
        if (commitSucceeded) rotate() else null

    /** Execute the final write only when the supplied read generation is still current. */
    fun <T> runIfCurrent(candidate: String, action: () -> T): T? =
        if (isCurrent(candidate)) action() else null

    fun isCurrent(candidate: String): Boolean =
        candidate.isNotBlank() && candidate == generation
}
