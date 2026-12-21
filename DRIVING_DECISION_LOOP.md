# Unified Driving Decision Loop

## Scope

This layer combines the existing GPS/phase telemetry, the live Uber/DiDi notification inbox, the shift economics assessment, and the in-motion zone advisor into one deterministic command. It is advisory only: it never taps another app, accepts or rejects a ride, starts navigation, or moves the vehicle.

## Five connected stages

1. Live signal intake and freshness. The live economics panel publishes an in-memory snapshot only while a newly received offer is active in empty-search phase. Stored/replayed notifications are cleared. The snapshot expires after 90 seconds; the provider package and timestamp are checked again by the arbiter.
2. Driving-phase priority. Passenger-onboard and unpaid-pickup phases take precedence over offers and empty-search movement. Unknown phase requires explicit driver selection.
3. Offer-to-economics binding. An economic card is accepted only when its offer ID exactly matches the current notification ID. Missing or invalid inputs, an incomplete operating cycle, an absent net estimate, or an action already performed block the command.
4. Movement arbitration and stability. Movement recommendations require fresh/aging GPS and an explicit confirmed destination. The final MOVE command must survive two separated observations over at least five seconds. A safe stop-and-wait recommendation is not delayed by movement hysteresis.
5. Unified screen and voice output. Screen interaction is permitted only in empty-search phase, with usable GPS and measured speed below 5 km/h. Otherwise output is voice-only. Ordinary speech is stabilized; stale-location warnings are immediate and deduplicated.

## Evidence boundaries

- Notification data originates from the device notification listener, not Uber/DiDi APIs. The event bus contains only the current active in-memory snapshot and clears it when the live window expires or the phase changes.
- A fresh notification by itself is not a complete ride calculation. The existing ShiftDecisionCoordinator requires fare basis/commission, pickup and paid-trip distances, empty-return distance and duration, vehicle costs, and configured minimum net thresholds. The live driving panel therefore presents a fresh offer as requiring evaluation until a complete economics card is explicitly linked to the same offer ID.
- GPS freshness describes timestamp age; it does not prove map-matched road position.
- Zone performance remains based on locally recorded completed rides or operating windows. This layer does not invent live market demand.
- No automatic ride interaction, automatic navigation, remote telemetry, new permissions, or cloud/Neon storage is added.

## Verification

Unit tests cover notification freshness boundaries, provider/source mismatch, phase priority, exact offer identity, incomplete economics, stale GPS movement blocking, driver-confirmation invariants, movement stability, and speech gating. CI and physical Android/Cairo road testing remain separate acceptance checks.
