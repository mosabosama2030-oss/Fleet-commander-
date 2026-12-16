# FC In-Motion Voice Stability

## Purpose

Prevent unstable, rapidly changing in-motion advice from being spoken as contradictory guidance.

## Policy

- The deterministic `InMotionDecisionEngine` remains the sole decision authority.
- The voice gate speaks only when voice output is enabled, the selected phase matches the decision phase, the driver is moving at or above 5 km/h, and the decision is explicitly `VOICE_ONLY`.
- `UNKNOWN` phase, missing/future location timestamps, stationary or unknown speed, and screen-allowed decisions are silent.
- Ordinary in-motion advice must have the same phase/action across at least two observations spanning at least five seconds.
- A recommendation change resets the stability observation window.
- Ordinary messages retain a 20-second minimum speech interval.
- A `STALE_TELEMETRY` warning bypasses the normal stability and cooldown delay, but only when its last location fix is no more than 120 seconds old. The same phase/action warning is deduplicated.
- Clock rollback fails closed.
- The gate does not accept/reject rides, navigate, control the vehicle, or mutate decision outputs.

## Scope

This gate applies only to the general in-motion advisor in `LiveDrivingPanel`. The separate `DrivingDecisionVoiceGate` for a new captured offer remains responsible for matching offer IDs, offer freshness, and driver confirmation.

## Validation

JVM tests cover stable observations, transient action flips, stale location warnings, stale-warning age cap, phase alignment, movement and voice gates, cooldown, reset, and clock rollback. Android Native CI runs unit tests and assembles a debug APK for the branch.
