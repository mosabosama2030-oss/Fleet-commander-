# Live Shift Decision Coordinator

The coordinator is the adapter boundary between notification-derived offer facts,
driver-entered values, and the deterministic local shift decision engine.

## Integration contract

- Populate `NotificationRideOfferFacts` only with unambiguous notification values.
- A notification distance must carry an explicit `OfferDistanceMeaning`; UNKNOWN never maps to pickup or paid-trip distance.
- Vehicle profile and operating assumptions are supplied as sourced values.
- Manual overrides take precedence. A partially supplied override is not hidden by falling back to notification data.
- Fare basis remains explicit. Commission is required only for gross-before-fee fares.
- Empty-return distance, passenger-ride duration, and empty-return duration are separate, sourced mandatory inputs. The coordinator derives full-cycle duration as ride duration plus empty-return duration; it never assumes return time is zero. Missing or invalid components block the recommendation.

## Output

`ShiftDecisionCard` is presentation-safe data for the app UI. It includes the Arabic recommendation,
missing/invalid inputs, calculated metrics and provenance. It always requires driver confirmation
and never performs an accept/reject action.

## Current boundary

This layer is a pure Kotlin adapter contract and does not directly instantiate Android services,
the notification parser, local stores, or Compose screens. A caller must map those concrete
types into the adapter contract. No data is transmitted to an LLM or network service.
