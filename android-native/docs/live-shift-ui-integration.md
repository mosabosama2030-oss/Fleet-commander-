# Live Shift UI Integration

The live decision panel is wired into `FleetCommanderApp` and consumes the existing
notification ingestion and driver-operations components.

## Data flow

1. `RideOfferNotificationListenerService` parses an allowlisted Uber Driver or DiDi Captain notification.
2. `RideOfferInboxStore` stores the structured event locally with encryption.
3. `RideOfferEventBus` publishes the parsed event to the running app.
4. `LiveShiftDecisionPanel` also loads the latest persisted event on screen entry.
5. `ShiftDecisionFactsMapper` maps the event, vehicle profile and explicit driver entries.
6. `ShiftDecisionSession` evaluates and exposes the latest immutable decision card.

## Input rules

- Notification fare is used only when the parser labels its currency as EGP.
- Notification distance is used only when its meaning is explicitly TO_PICKUP or TRIP.
- Fare basis must be selected by the driver: gross before fee or driver payout after fee.
- Commission is required only for gross fares.
- Pickup/trip distances can be manually overridden.
- Empty-return distance, total duration, and other costs must be entered explicitly.
- Enter 0 for a cost or distance only when the driver confirms that zero is correct.
- Fuel consumption, fuel price, maintenance, and profitability targets come from the saved vehicle profile; missing profile values remain missing.

## Privacy and safety

- Decision arithmetic runs locally in the app process.
- No offer fields are passed to Groq, Gemini, or another LLM.
- No network request or ride-accept/reject action is triggered by the panel.
- The output is advisory and requires the driver's own confirmation.
- The panel shows input provenance, missing inputs and invalid inputs.

## CI

The Android workflow branch filters were extended for the integration base and head branches,
so both the feature push and pull request can receive the repository's unit-test and debug-APK
workflow. A successful workflow is still required before build validation can be claimed.

## Device acceptance still required

A real-device check is still needed to confirm notification permission, real Uber/DiDi wording,
offer freshness and Android Keystore behavior on the target phone. Parser fixtures and CI do not
prove behavior against live driver-app notifications.
