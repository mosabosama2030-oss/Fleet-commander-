# Live Shift Android Integration

## Scope

This change connects the existing notification inbox and encrypted driver-operations profile
to the shift decision coordinator through an Android Compose panel.

## Data mapping

- Offer fare is taken from a notification only when the parsed currency is explicitly EGP.
- A notification distance maps to pickup or paid-trip distance only when its parser meaning is explicit.
- The current notification parser does not expose a dependable duration, so duration is a manual required input.
- Fare basis is a deliberate driver selection. Gross fare requires a commission percentage; post-fee payout does not.
- Empty-return distance and other trip-specific costs require explicit manual input. Enter 0 only when the driver confirms there is no cost.
- Fuel consumption, fuel price, maintenance and profitability targets are loaded from the encrypted vehicle profile. Missing profile values remain missing.

## UI behavior

The live panel observes the notification event bus and encrypted inbox, reloads the vehicle profile when it is saved,
shows the latest offer facts, and calculates a decision on driver request. Any new offer or edited input invalidates
the displayed result until recalculation.

The result shows its recommendation, missing/invalid fields, profitability metrics, and input provenance.
It always requires driver confirmation and never accepts, rejects, clicks, or automates a ride.

## Privacy

The adapter and decision calculation are local Kotlin code. No notification or driver-operation data is sent to
Groq, Gemini, or another network service by this integration.
