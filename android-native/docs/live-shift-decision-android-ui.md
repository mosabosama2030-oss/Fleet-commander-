# Live Shift Android UI Bridge

## Connected runtime path

1. `RideOfferNotificationListenerService` reads only allowlisted driver-app notifications.
2. `RideOfferParser` produces structured `RideOfferEvent` data.
3. The listener persists the event through `RideOfferInboxStore`, then publishes it on `RideOfferEventBus`.
4. `LiveShiftDecisionPanel` observes the event bus, loads the vehicle profile from `DriverOperationsStore`, and maps the notification using `RideOfferShiftFactMapper`.
5. `ShiftDecisionSession` calls the deterministic coordinator/engine and exposes a decision card in Compose.

## Data integrity rules

- Notification fare is passed into the engine only when the parser explicitly identified EGP.
- Pickup/trip distance meaning is preserved; UNKNOWN is never guessed.
- The current notification parser does not extract duration, so the panel requires manual duration input.
- Fare basis is selected explicitly by the driver: payout after fee or gross before fee.
- Empty-return distance and other costs are explicit manual inputs. Enter zero only when that is the known value.
- Fuel consumption, fuel price, maintenance assumptions, and profitability targets are loaded from the saved local vehicle profile. Missing profile fields stay missing.
- A manually entered value takes precedence over the notification value. Invalid non-empty input becomes invalid data and is not silently replaced.

## Freshness and driver control

- The encrypted inbox's latest record is shown as history only; it does not trigger a recommendation.
- A recommendation is calculated only for an event delivered by the live in-process event bus within 120 seconds of the notification timestamp. This is an app-side freshness gate, not a claim about Uber/DiDi offer expiry.
- At the end of the two-minute window, the in-memory decision is cleared.
- The UI instructs the driver to confirm that the offer is still visible inside the original driver app.
- The UI only presents a recommendation. It cannot click, accept, reject, or otherwise act on the offer.

## Privacy

The panel reads structured events from the existing encrypted inbox and local vehicle profile. It does not send notifications, operating data, or ride values to Groq, Gemini, or another network service.
