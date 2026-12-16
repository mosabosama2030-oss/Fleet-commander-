# FC Decision Orchestration — In-Motion Offer Voice

## Purpose

Route the existing deterministic live-offer recommendation to the driver's Egyptian-Arabic voice channel while moving, without adding a second fare calculator or automating a ride action.

## Data path

1. `RideOfferNotificationListenerService` parses a supported provider notification into a structured `RideOfferEvent`.
2. `LiveShiftDecisionPanel` combines the event with explicit driver inputs and the encrypted local vehicle profile. Passenger-ride duration and empty-return duration are entered separately; both sources are retained, and the coordinator derives their full-cycle total. Missing return time blocks scoring rather than becoming zero.
3. `RideOfferShiftFactMapper` and `ShiftDecisionSession` produce the existing `ShiftDecisionCard`.
4. `DrivingDecisionVoiceGate` checks the selected operational phase, live GPS freshness, offer freshness, matching offer ID, completed recommendation, driver-confirmation boundary, and duplicate/cooldown state.
5. The existing `OnDeviceVoiceController` speaks the recommendation when voice output is enabled.

The voice gate does not recalculate fare, commission, vehicle cost, or shift economics. The existing decision session remains the calculation authority for the live offer and passes full-cycle duration (passenger ride plus empty return) to the shared deterministic economics kernel.

## Speech eligibility

A message is eligible only when all conditions hold:

- The driver explicitly selected `SEARCHING_EMPTY`.
- GPS speed is known and at least 5 km/h.
- The last location fix is no older than 30 seconds and is not future-dated.
- The offer is no older than 120 seconds and is not future-dated.
- The decision card belongs to the same offer ID.
- The recommendation is `ACCEPT`, `WAIT`, or `SKIP`; incomplete or invalid cards are silent.
- Driver confirmation is required and no automatic ride action has occurred.
- Voice output is enabled.

A recommendation is spoken once per offer/recommendation pair, with a 20-second minimum interval between spoken messages.

## Phase safety and interaction

- `APPROACHING_PICKUP_UNPAID`: clear any pending new-offer decision; do not speak a recommendation for another offer.
- `PASSENGER_ONBOARD`: clear any pending new-offer decision; do not speak a recommendation for another offer.
- `UNKNOWN`: ask the driver to select an explicit phase; do not score a new offer.
- While speed is at least 5 km/h, or GPS has started but speed is unknown, hide offer editing and dismissal controls. The live decision can still be spoken when all freshness gates pass.

## Boundaries

- No Uber/DiDi API, network LLM, automatic accept/skip, cancellation, navigation, or vehicle control is introduced.
- The driver remains responsible for checking that the offer is still visible and deciding inside the provider app.
- This PR does not establish physical-device microphone/TTS behavior, GPS quality across OEMs, or road-safety validation. Those remain device tests.
