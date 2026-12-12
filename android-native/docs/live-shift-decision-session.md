# Live Shift Decision Session

This in-memory session layer consumes `NotificationRideOfferFacts` and
`ShiftOperationalFacts` through `ShiftDecisionCoordinator`, then exposes an
immutable `ShiftDecisionSessionState` for a ViewModel or screen observer.

## Lifecycle

1. `onOfferReceived` starts a fresh active offer evaluation.
2. An identical delivery for the same non-null offer ID is idempotent.
3. A new offer replaces the active offer and advances the revision.
4. `onOperatingFactsChanged` recalculates the active offer when driver inputs change.
5. `dismissCurrentOffer` requires the expected offer ID, preventing stale UI callbacks
   from dismissing a newer offer.
6. `clear` removes the active offer and its inputs from this in-memory object.

## Safety and privacy boundary

- Session data is in-memory only; no persistence or network transport is added.
- Raw notification text is not accepted or exposed by this API.
- The returned decision card still requires driver confirmation.
- Dismissing a card is not an accept/reject action.
- The class has no Android, Compose, coroutine, or LLM dependency.

## Integration status

An Android ViewModel or notification bridge can call this API and publish each
returned state to the UI. This PR intentionally does not guess the concrete
notification listener, app store, ViewModel, or Compose APIs in the existing app.
Those project-specific bindings remain a separate integration step.
