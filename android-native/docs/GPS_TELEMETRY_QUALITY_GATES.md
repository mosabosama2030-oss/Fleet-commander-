# GPS Telemetry Quality Gates — Fleet Commander

**Status:** Implemented in the GPS quality branch; CI validation is required before merge.
**Scope:** On-device filtering and aggregation only. No raw coordinates are persisted or transmitted.

## Processing pipeline

1. Validate latitude/longitude ranges, finite values, positive accuracy and timestamp, and provider speed range.
2. Reject a fix whose horizontal accuracy exceeds 35 m.
3. Establish an in-memory anchor on the first accepted fix; do not infer distance from an unknown starting point.
4. Reject non-monotonic timestamps.
5. When the interval from the previous accepted fix exceeds 60 seconds, accept the new fix as a fresh anchor but add no distance and derive no speed from the unobserved interval.
6. For normal intervals, reject implausible jumps using the speed-and-uncertainty envelope below.
7. Accumulate displacement from the last distance anchor only after it reaches 8 m. Smaller movements remain pending so slow crawling is not discarded.
8. Resolve the H3 cell from accepted fixes. The first known cell is immediate; subsequent cell changes need two consecutive accepted observations of the same candidate cell.
9. Publish and persist aggregate distance, speed, timestamps and a coarse H3 cell only.

## Distance and jump equations

For two GPS fixes with latitude φ and longitude λ in radians, haversine distance is:

```text
a = sin²((φ₂ − φ₁)/2)
  + cos(φ₁) × cos(φ₂) × sin²((λ₂ − λ₁)/2)

d = 2 × R × atan2(√a, √(1 − a))
R = 6,371,000 metres
```

A normal interval is accepted only when:

```text
Δt > 0
Δt ≤ 60 seconds
d_step ≤ 44.44 × Δt_seconds + max(50, 2 × (accuracy_prev + accuracy_current))
```

The 44.44 m/s envelope is a conservative plausibility ceiling (about 160 km/h), not a target speed. The uncertainty allowance avoids rejecting a plausible fix solely because the reported accuracy circles are non-zero.

Distance accumulation uses:

```text
d_anchor = haversine(last_distance_anchor, current_fix)
if d_anchor ≥ 8 metres:
    total_distance += d_anchor
    last_distance_anchor = current_fix
else:
    total_distance unchanged
```

The anchor is not moved for sub-threshold fixes, preserving cumulative slow-crawl movement while suppressing small GPS jitter.

## Gap handling

When `Δt > 60 seconds`, the current point becomes both the previous-point and distance anchor. The system records the fresh timestamp and provider-reported speed (when present), but does not add the straight-line gap or derive average speed across it. This deliberately undercounts unobserved travel rather than fabricating a route through roads the vehicle may not have taken.

A long gap also clears any pending H3-cell transition candidate. The first accepted fix after the gap can establish only the first candidate observation; a later consecutive accepted fix must confirm the new cell. A pre-gap observation can never be combined with a post-gap observation to commit a zone transition.

## H3 boundary stability

- H3 resolutions 7–9 remain configurable.
- An initial valid cell is accepted immediately.
- A change from confirmed cell A to candidate cell B is committed after two consecutive accepted fixes map to B.
- A fix returning to A clears the pending B candidate.
- Until confirmation, A and its search dwell start time remain unchanged.
- On confirmation, the dwell timer starts at the confirming fix timestamp.
- If H3 indexing fails for a fix, the last confirmed cell is retained.

## H3 zone identity and operating-window capture

- The current valid H3 cell is the default zone key when the driver has not entered a named zone override.
- When recording a completed operating window, leaving the zone field blank binds the sample to the current valid H3 cell.
- An explicit driver-entered zone label takes precedence, so historical named zones remain supported.
- Missing or malformed H3 identifiers remain unknown; the app does not guess a zone name from coordinates.
- This is user-initiated capture only. It does not create operating samples automatically or imply a live market-demand feed.

## Live GPS freshness feedback

The driving panel classifies timestamp freshness independently from horizontal accuracy:
- **Fresh:** fix age up to 15 seconds.
- **Aging:** more than 15 seconds and up to 30 seconds.
- **Stale:** more than 30 seconds, matching the in-motion decision engine's telemetry freshness gate.
- Missing, non-positive, or future timestamps are shown as unavailable/invalid.
- The decision adapter rounds positive age up to the next whole second: 30,000 ms remains eligible; 30,001 ms becomes 31 seconds and is stale. It never truncates 30.9 seconds to 30.
- Live movement ranking is suppressed unless freshness is FRESH or AGING (at most 30,000 ms). NO_FIX, INVALID_TIME and STALE cannot authorize reposition advice.

The panel also displays the accumulator's rejected-fix counter. This counter indicates filtered readings; it is not a percentage and does not measure GPS accuracy. The policy reports timestamp age only and must not be described as an accuracy estimate.

## Confirmed routes and movement stability

- A manually entered destination route is not usable until the driver explicitly confirms the destination ID, distance and duration together.
- Editing the destination, distance or duration clears the confirmation. A confirmed route expires after two minutes; future timestamps and invalid values fail closed.
- Multi-destination routes use the same configurable freshness window in the ranker.
- A best-zone candidate must remain the same across at least two observations separated by four seconds and spanning at least five seconds before it becomes a confirmed movement recommendation.
- A changed or missing candidate immediately withdraws the previous recommendation. A sampling gap longer than twenty seconds restarts the stability window.
- These gates only stabilize advice. They do not request directions, start navigation, or move the vehicle.

## Shared vehicle operating-cost equation

For a confirmed route leg with distance (d) km and duration (t) minutes:

```text
fuel_liters = d × consumption_liters_per_100km / 100
fuel_cost = fuel_liters × fuel_price_per_liter
wear_cost = d × maintenance_cost_per_km
time_cost = (t / 60) × driver_time_value_per_hour
total_leg_cost = fuel_cost + wear_cost + time_cost
```

The same deterministic calculator is used for unpaid pickup approach and zone repositioning. Invalid, non-finite or overflowing inputs return no cost estimate; they never produce an Infinity/NaN monetary figure. It does not infer traffic time, route shape, or unentered repair costs.

## Shift-goal feasibility forecast

The current source-selected zone cohort is kept intact; completed rides and operating windows are never pooled. Let:

```text
goal_gap = max(0, target_net - actual_net)
required_net_per_hour = goal_gap / (remaining_minutes / 60)
required_net_per_km = goal_gap / remaining_kilometers
capacity_by_time = median_net_per_hour × remaining_minutes / 60
capacity_by_distance = median_net_per_km × remaining_kilometers
projected_additional_net = min(capacity_by_time, capacity_by_distance, goal_gap)
```

Positive capacities are capped at the remaining goal gap; negative realized zone rates remain negative loss evidence. The forecast reports whether the current sample can cover the gap and whether time or distance is the tighter constraint. Missing, thin, stale or future-dated evidence yields NEEDS_EVIDENCE, not a zero-income assumption.

## Phase-scoped distance and GPS gap reconciliation

- Total accepted distance is partitioned by the driver's explicitly selected phase: empty search, unpaid pickup approach, and passenger-onboard trip. GPS speed never changes the phase.
- When the driver changes phase, the distance anchor is reset to the last accepted fix so a segment is not charged to both phases.
- If the accumulator is re-created while a persisted last-fix timestamp exists, the first accepted new fix is treated as an unobserved gap. The same applies when the time between accepted fixes exceeds 60 seconds.
- Each such gap increments `unobservedGapCount`, preserves prior observed distance, and invalidates any previous odometer correction. The missing route is never estimated from a straight line.
- A gap event and its correction invalidation are persisted immediately, even when the normal periodic/distance persistence threshold has not been reached.
- Remaining shift kilometres are blocked while a GPS gap is unreconciled. The driver must enter the **total additional kilometres driven during all recorded gaps**, read from the vehicle trip meter. An explicit zero is allowed only after the driver confirms no movement during those intervals.
- After a new gap, the prior correction is cleared and must be reconciled again. This prevents an old correction from silently authorizing later distance-budget decisions.

The shift distance equation after reconciliation is:

```text
accounted_km = distance_before_tracking_km
             + gps_observed_total_km
             + trip_meter_gap_correction_km
remaining_km = max(0, shift_limit_km - accounted_km)
```

When gaps exist and no correction is entered, the engine returns `NEEDS_GAP_RECONCILIATION`; it does not expose a remaining-kilometre value to the offer/movement/goal-forecast path.

## Empty-search fuel and wear ledger

For GPS-observed movement in the explicitly selected empty-search phase:

```text
fuel_liters = empty_search_observed_km × fuel_liters_per_100km / 100
fuel_cost_egp = fuel_liters × fuel_price_egp_per_liter
wear_cost_egp = empty_search_observed_km × maintenance_cost_egp_per_km
known_empty_search_cost = fuel_cost_egp + wear_cost_egp
```

- This ledger estimates fuel and configured maintenance wear only; it excludes time opportunity cost, parking, tolls, repairs and any other unconfigured costs.
- When any GPS gap exists, the displayed amount is explicitly marked as a lower bound for observed distance. It is not presented as the driver's complete actual expense.
- Missing vehicle cost inputs produce `NEEDS_VEHICLE_PROFILE`, not zero cost. Non-finite or overflowing arithmetic produces no monetary estimate.
- No fuel usage or cost is inferred from a route that GPS did not observe.

## Storage compatibility

Driving telemetry format V6 adds:
- GPS trip-meter gap correction inside the shift budget.
- Phase-scoped accumulated kilometres for empty search, unpaid pickup approach and passenger trips.
- The unobserved GPS-gap counter.

The decoder continues to accept V2–V5 payloads. Older snapshots initialise the V6 additions to zero/null; no historical gap is invented. A new process start after a persisted last fix is conservatively treated as a gap, and the prior correction is invalidated until reconciled.

## Safety and data boundaries

- GPS coordinates remain in memory only inside the accumulator.
- Persisted telemetry contains aggregate distance, speed, timestamps, counters and H3 cell ID, not latitude or longitude.
- Stale telemetry must not authorize a movement recommendation; the decision engine separately checks fix age.
- GPS speed never infers whether a passenger is onboard. The driver explicitly selects the operating phase.
- The engine remains advisory. It does not accept/reject rides or move the vehicle automatically.

## Known limitations

- Haversine displacement is straight-line point-to-point distance, not road-network distance or certified odometer distance.
- A gap longer than 60 seconds is intentionally omitted from the accumulated distance.
- H3 cell confirmation adds one accepted-fix of transition latency.
- Physical Android handset validation, OEM battery-management behavior, and real Cairo GPS multipath behavior still require field testing.
