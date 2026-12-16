# Adaptive Zone Performance Intelligence

## Status and scope

This layer is a deterministic, offline retrospective engine over two distinct, manually confirmed sources: completed-ride outcomes and complete operating windows. Completed rides may use an exact provider-qualified decision snapshot for their original observation time; complete windows are entered separately by the driver. The cohorts are never pooled. The current selection, freshness, V6 persistence, and manual-capture contract is maintained in [unified-zone-evidence.md](./unified-zone-evidence.md), which is the source of truth for current behavior.

It does **not** discover live demand, infer traffic, scrape platform internals, train a model, or claim statistical certainty. Sample maturity is a sample-size label, not a confidence interval.

## Evidence contract

A usable completed-ride sample requires:

- Completed ride status.
- Actual payout and all actual costs, so actual net is computable.
- Actual total operating distance greater than zero.
- Actual duration greater than zero.
- A stable zoneId key and waitBeforeRideMinutes together.

A separate complete operating-window sample records one driver-confirmed interval in one stable zone. It includes waiting, empty circulation, unpaid pickup, passenger driving, and all actual costs for that same window. It stores the window end (observedAtEpochMillis) separately from entry time (recordedAtEpochMillis). Its interval must not overlap another saved window. See [the unified contract](./unified-zone-evidence.md) for validation limits and exact capture behavior.

Zone keys are identifiers such as nasr-city or an externally generated coarse cell token. The app does not store raw latitude/longitude in this record. Do not enter an address, personal information, or coordinates as a zone key.

## Calculations

For each completed ride:

actualNet = actualDriverPayout - fuel - maintenance - otherCosts

observedElapsedMinutes = actualDurationMinutes + waitBeforeRideMinutes

observedNetPerHour = actualNet / (observedElapsedMinutes / 60)

observedNetPerKm = actualNet / actualTotalDistanceKm

The completed-ride cohort is summarized with separate per-ride medians for net/hour, net/km, pre-ride wait, and net/ride.

For each complete operating window:

observedNetPerHour = actualNetForWindow / (operatingMinutes / 60)

observedNetPerKm = actualNetForWindow / operatingKilometers

The operating-window cohort has its own separate net/hour and net/km medians. A full operating window can already contain a completed ride recorded in the journal, so the cohorts are never added together or blended into one median or sample count.

For linked rides, evidence freshness uses the exact offer-time snapshot timestamp (same provider, offer ID, and zone), not the later time when the driver enters the completed ride in the journal. Neither source proves market-wide demand or a full-shift forecast beyond the measured interval.

## Live guidance contract

The engine emits an InMotionZoneEstimate from exactly one source cohort:

- **Complete operating windows take precedence** when at least five valid, non-overlapping windows fall within the preceding six hours and the newest window ended no more than 15 minutes ago.
- Otherwise, **completed rides are the fallback** when at least five individually fresh completed-ride observations fall within the preceding 15 minutes.
- The two cohorts are never combined to reach five samples.
- Both median profitability rates must be finite. Negative net/hour or net/km values remain eligible because they are real loss evidence, not missing data.

The live decision engine retains negative current-zone rates as the stay baseline, so a loss-making area is not silently converted to zero when comparing an alternative. Positive earning capacity remains capped at the remaining goal; any non-finite derived result fails closed. The engine also applies phase, GPS freshness, shift-time, remaining-kilometre, vehicle-cost, and reposition-cost gates. The driver must supply/confirm current area, alternative area when not using the best evidence-backed alternative, and route distance/time. No repositioning or ride acceptance occurs automatically.

## Persistence and migration

Driver operation storage format **V6** appends complete operating-window samples after decision snapshots. V5 introduced decision-snapshot zone and wait metadata; V4 introduced nullable zone metadata on ride records; V2 and V3 introduced earlier offer/snapshot fields. The V6 decoder retains the V1–V5 read paths, does not retroactively assign zones to old rides, rejects unsupported versions and trailing bytes, and keeps the existing Android Keystore AES-GCM encrypted file as the storage boundary. Plaintext fixture tests cover all V1–V6 decode paths; encrypted-file/Keystore migration still requires physical-device verification.

## Automatic H3 capture and privacy boundary

The Android GPS accumulator now converts each accepted in-memory fix to an H3 cell using the official H3 Java binding. The configured resolution is selectable from R7 to R9, with R8 as the default. A cell token and the time the driver entered the current search cell are retained in the encrypted local telemetry snapshot; raw latitude and longitude are not serialized, sent, or logged by the adapter.

A live offer decision snapshot receives the H3 cell only when:

- The driver explicitly selected SEARCHING_EMPTY.
- A GPS fix exists no more than 30 seconds before the offer timestamp.
- The H3 cell and search-entry timestamp are available.
- The search-entry timestamp is not later than the offer timestamp.

The snapshot stores the H3 cell and computed dwell minutes together. If GPS evidence is unavailable, the decision snapshot is retained without a zone and is not assigned a guessed location. A later fresh signal may enrich only missing zone metadata; the original decision economics and capture timestamp remain unchanged.

The ride journal can prefill the zone and waiting time from the selected originating decision snapshot. Manual zone and wait entry remains available for older records or missing GPS evidence.

## Remaining integration boundary

This is historical driver-outcome intelligence, not live demand estimation. H3 cells identify spatial buckets but do not tell the app how many platform requests are available, how many drivers are nearby, or the current traffic. No Uber/DiDi private APIs, traffic feed, or live request telemetry are connected. Route distance/time remain explicit driver inputs, and reposition decisions continue to require the existing in-motion engine's cost and feasibility gates. A map overlay and external live-demand heat map are not yet implemented.


## Multi-destination reposition ranking

`ZoneRepositionRankingEngine` ranks supplied destination zones using the same source-selected estimate returned by ZonePerformanceIntelligenceEngine: either the eligible operating-window cohort or the eligible completed-ride cohort. It does not pool their rates. It requires a fresh route observation for each destination (2-minute default route freshness), a current zone with enough fresh samples, and valid vehicle/shift inputs.

For the current area, expected earnings are capped by the smallest of:
- Remaining net goal gap.
- Median net/hour × remaining shift time.
- Median net/km × remaining shift distance.

For a destination, the engine deducts route time and route distance from the shift budgets, computes the same capped earnings capacity, then deducts fuel, wear, and driver-time cost for the reposition leg. It only marks a destination recommendable when the post-move advantage exceeds the stricter of the absolute and percentage thresholds. Missing/stale routes, thin/old zone samples, invalid vehicle costs, or a completed shift target fail closed.

The ranker accepts route observations as inputs; it does not fetch routes, estimate traffic, or initiate navigation. The live screen now accepts up to 12 driver-confirmed route rows in the format `zoneId|distanceKm|durationMinutes`, timestamps them at confirmation, and expires them after two minutes. The ranking result becomes the selected alternative for the existing deterministic in-motion engine, so stale/missing multi-route inputs do not fall back to a conflicting single-destination recommendation. Route acquisition is still manual; an approved trusted route source is required for automatic route refresh.


## Manual route candidate input and live decision binding

While stopped in SEARCHING_EMPTY, the live panel accepts up to 12 destination route rows in the form `zoneId|distanceKm|durationMinutes`. Each explicit confirmation timestamps the rows; the ranker rejects them after two minutes. Editing the text clears the confirmed candidates. The resulting best candidate (only when its net advantage passes the engine thresholds) is passed to the existing in-motion decision adapter. When multi-destination routes are present but none is recommendable or fresh, the single-destination fallback is suppressed, avoiding contradictory advice. The fields remain behind the stationary-screen interaction gate; during movement the existing voice-only policy remains in force.


## Live-evidence freshness contract

Historical reports retain valid tagged outcomes for retrospective comparison. A live zone estimate is stricter: it evaluates each observation timestamp independently, rejects malformed, non-finite, overlapping, stale, and future evidence, then selects one eligible source cohort under the five-sample rules above. Negative actual outcomes are not filtered out; losses remain in the cohort and in the median calculation. A single recent ride cannot refresh a cohort made mostly of old rides; each selected sample must independently meet its source-specific freshness window. Snapshot timestamps are borrowed only for an exact offer-ID, same-provider, same-zone match.

The selected H3 resolution is a driver preference and survives shift resets. A new shift clears the previous cell and dwell timer, then waits for a fresh GPS fix to establish the new shift's search area. Raw coordinates remain transient inputs to H3 bucketing and are not persisted.


## Goal-capped movement economics

The in-motion fallback comparison now caps both stay and move earning capacity at the remaining shift-goal gap. It therefore does not recommend driving to a stronger zone merely to earn beyond the driver's registered target. Derived fuel, wear, time, and advantage calculations are checked for finite results; overflow fails closed as NEEDS_DATA. Earning capacity is multiplied using a goal-capped operation, so very large but finite historical rates are bounded by the actual remaining goal without creating an intermediate overflow. The same fail-closed behavior applies when the shift-goal gap or required earning pace overflows.


## Observed offer-flow intelligence

The offer-flow engine groups complete decision snapshots by the driver's current, fresh H3 cell over a rolling 30-minute window. It reports ACCEPT / WAIT / SKIP counts, the share below the driver's configured profitability floors, medians of estimated net results, and the median gap between recorded decisions. A provider-qualified offer ID prevents cross-platform ID collisions while duplicate records for the same provider/offer are collapsed to the latest timestamp.

The UI labels this as recorded, complete offer decisions—not total demand or platform-wide supply. Sparse samples remain INSUFFICIENT, and the signal does not independently authorize repositioning. A movement recommendation still requires fresh location, route distance/time, vehicle costs, and the separate net-benefit comparison.


## Provider-scoped offer identity

A source offer ID is not globally unique across driver platforms. Snapshot persistence, idempotent enrichment, journal linking, retrospective outcome analysis, calibration, zone timestamp attribution, and short-window offer-flow deduplication use the normalized pair (provider, offer ID). Two platforms may therefore retain the same external ID without overwriting one another or making a correctly matched outcome ambiguous. Duplicate captures inside the same provider namespace remain idempotent or ambiguous according to the relevant contract.
