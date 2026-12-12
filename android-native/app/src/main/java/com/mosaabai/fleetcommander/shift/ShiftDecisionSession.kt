package com.mosaabai.fleetcommander.shift

enum class ShiftSessionStatus {
    EMPTY,
    ACTIVE,
    DISMISSED
}

/**
 * Small immutable state intended for a screen/ViewModel observer.
 * No raw notification text or ride-history records are exposed here.
 */
data class ShiftDecisionSessionState(
    val status: ShiftSessionStatus = ShiftSessionStatus.EMPTY,
    val revision: Long = 0L,
    val offerId: String? = null,
    val receivedAtEpochMillis: Long? = null,
    val decisionCard: ShiftDecisionCard? = null
)

/**
 * In-memory session reducer for live ride offers.
 *
 * The Android notification listener or app ViewModel can feed parsed facts
 * into this class and publish the returned immutable state to the UI.
 *
 * This class does not persist offers, retain raw notification text, perform
 * network calls, invoke an LLM, or accept/reject a ride.
 */
class ShiftDecisionSession(
    private val coordinator: ShiftDecisionCoordinator = ShiftDecisionCoordinator()
) {
    private var state = ShiftDecisionSessionState()
    private var latestNotification: NotificationRideOfferFacts? = null
    private var latestOperations: ShiftOperationalFacts? = null

    @Synchronized
    fun currentState(): ShiftDecisionSessionState = state

    /**
     * Starts or replaces the active offer. A repeated notification with the
     * same non-null offer ID and identical facts is idempotent.
     */
    @Synchronized
    fun onOfferReceived(
        notification: NotificationRideOfferFacts,
        operations: ShiftOperationalFacts,
        receivedAtEpochMillis: Long
    ): ShiftDecisionSessionState {
        require(receivedAtEpochMillis >= 0L) {
            "receivedAtEpochMillis must be non-negative"
        }

        val incomingId = notification.offerId.value
        val currentId = state.offerId
        val isDuplicate = state.status == ShiftSessionStatus.ACTIVE &&
            incomingId != null &&
            incomingId == currentId &&
            notification == latestNotification &&
            operations == latestOperations

        if (isDuplicate) return state

        latestNotification = notification
        latestOperations = operations
        state = ShiftDecisionSessionState(
            status = ShiftSessionStatus.ACTIVE,
            revision = nextRevision(),
            offerId = incomingId,
            receivedAtEpochMillis = receivedAtEpochMillis,
            decisionCard = coordinator.evaluate(notification, operations)
        )
        return state
    }

    /**
     * Re-evaluates the current offer when the driver edits operating inputs
     * (for example, empty-return distance or other operating costs).
     * Dismissed/empty sessions are not silently reopened.
     */
    @Synchronized
    fun onOperatingFactsChanged(
        operations: ShiftOperationalFacts
    ): ShiftDecisionSessionState {
        val notification = latestNotification
        if (state.status != ShiftSessionStatus.ACTIVE || notification == null) {
            return state
        }
        if (operations == latestOperations) return state

        latestOperations = operations
        state = state.copy(
            revision = nextRevision(),
            decisionCard = coordinator.evaluate(notification, operations)
        )
        return state
    }

    /**
     * Dismissal is guarded by offer ID so an old UI callback cannot dismiss
     * a newer offer. Dismissal is UI-only and does not imply a ride action.
     */
    @Synchronized
    fun dismissCurrentOffer(expectedOfferId: String?): ShiftDecisionSessionState {
        if (expectedOfferId.isNullOrBlank() ||
            state.status != ShiftSessionStatus.ACTIVE ||
            expectedOfferId != state.offerId
        ) {
            return state
        }

        state = state.copy(
            status = ShiftSessionStatus.DISMISSED,
            revision = nextRevision()
        )
        latestNotification = null
        latestOperations = null
        return state
    }

    /**
     * Removes the in-memory offer and inputs. The revision advances so
     * observers can distinguish a clear action from an unchanged empty state.
     */
    @Synchronized
    fun clear(): ShiftDecisionSessionState {
        if (state.status == ShiftSessionStatus.EMPTY &&
            latestNotification == null &&
            latestOperations == null
        ) {
            return state
        }

        state = ShiftDecisionSessionState(revision = nextRevision())
        latestNotification = null
        latestOperations = null
        return state
    }

    private fun nextRevision(): Long {
        check(state.revision < Long.MAX_VALUE) {
            "Shift decision session revision exhausted"
        }
        return state.revision + 1L
    }
}
