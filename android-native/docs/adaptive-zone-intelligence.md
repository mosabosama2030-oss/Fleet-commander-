# Adaptive Zone Performance Intelligence

## Status and scope

This layer is a deterministic, offline retrospective engine. It learns only from manually confirmed completed rides linked to an exact offer decision snapshot that contains both a stable coarse area key and the recorded search/wait time before that offer. Manual zone-and-wait entry remains a fallback for older or unlinked rides.

It does **not** discover live demand, infer traffic, scrape platform internals, train a model, or claim statistical certainty. Sample maturity is a sample-size label, not a confidence interval.

## Evidence contract

A usable ride-to-zone sample requires:

- Completed ride status.
- Actual payout and all actual costs, so actual net is computable.
- Actual total operating distance greater than zero.
- Actual duration greater than zero.
- A stable zoneId key and waitBeforeRideMinutes together.

Zone keys are identifiers such as nasr-city or an externally generated coarse cell token. The app does not store raw latitude/longitude in this record. Do not enter an address, personal information, or coordinates as a zone key.

## Calculations

For each completed ride:

actualNet = actualDriverPayout - fuel - maintenance - otherCosts

observedElapsedMinutes = actualDurationMinutes + waitBeforeRideMinutes

observedNetPerHour = actualNet / (observedElapsedMinutes / 60)

observedNetPerKm = actualNet / actualTotalDistanceKm

Each zone is summarized using the median of per-ride rates to reduce the influence of a single unusual fare or long wait. Its latest included completion timestamp is retained as evidence freshness.

The hourly metric includes only the wait explicitly recorded before that offer plus the duration entered for the completed ride. For linked offers, evidence freshness is based on the offer-time snapshot timestamp, not the later time when the driver enters the completed ride in the journal. It does not include unrecorded waiting, repositioning, breaks, or unrelated deadhead travel. Therefore it is an observed sample, not a full-shift profit forecast.

## Live guidance contract

The engine emits an InMotionZoneEstimate only when:

- At least five eligible completed samples exist.
- The newest sample is not in the future and is no older than 15 minutes by default.
- Both median profitability rates are finite. Negative net/hour or net/km values remain eligible because they are real loss evidence, not missing data.

The live decision engine retains negative current-zone rates as the stay baseline, so a loss-making area is not silently converted to zero when comparing an alternative. Positive earning capacity remains capped at the remaining goal; any non-finite derived result fails closed. The engine also applies phase, GPS freshness, shift-time, remaining-kilometre, vehicle-cost, and reposition-cost gates. The driver must supply/confirm current area, alternative area when not using the best evidence-backed alternative, and route distance/time. No repositioning or ride acceptance occurs automatically.

## Persistence and migration

Driver operation storage format v5 adds decision-snapshot zone and wait metadata; format v4 introduced nullable zone metadata on ride records. Versions 1–3 decode with older fields absent, and older ride history is not retroactively assigned a zone. The existing Android Keystore AES-GCM encrypted file remains the storage boundary.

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

`ZoneRepositionRankingEngine` ranks any supplied set of destination zones using the same completed-ride evidence. It requires a fresh route observation for each destination (2-minute default route freshness), a current zone with enough fresh samples, and valid vehicle/shift inputs.

For the current area, expected earnings are capped by the smallest of:
- Remaining net goal gap.
- Median net/hour × remaining shift time.
- Median net/km × remaining shift distance.

For a destination, the engine deducts route time and route distance from the shift budgets, computes the same capped earnings capacity, then deducts fuel, wear, and driver-time cost for the reposition leg. It only marks a destination recommendable when the post-move advantage exceeds the stricter of the absolute and percentage thresholds. Missing/stale routes, thin/old zone samples, invalid vehicle costs, or a completed shift target fail closed.

The ranker accepts route observations as inputs; it does not fetch routes, estimate traffic, or initiate navigation. The live screen now accepts up to 12 driver-confirmed route rows in the format `zoneId|distanceKm|durationMinutes`, timestamps them at confirmation, and expires them after two minutes. The ranking result becomes the selected alternative for the existing deterministic in-motion engine, so stale/missing multi-route inputs do not fall back to a conflicting single-destination recommendation. Route acquisition is still manual; an approved trusted route source is required for automatic route refresh.


## Manual route candidate input and live decision binding

While stopped in SEARCHING_EMPTY, the live panel accepts up to 12 destination route rows in the form `zoneId|distanceKm|durationMinutes`. Each explicit confirmation timestamps the rows; the ranker rejects them after two minutes. Editing the text clears the confirmed candidates. The resulting best candidate (only when its net advantage passes the engine thresholds) is passed to the existing in-motion decision adapter. When multi-destination routes are present but none is recommendable or fresh, the single-destination fallback is suppressed, avoiding contradictory advice. The fields remain behind the stationary-screen interaction gate; during movement the existing voice-only policy remains in force.


## Live-evidence freshness contract

Historical reports retain every valid tagged outcome for retrospective comparison. A live zone estimate is stricter: the engine evaluates each observation timestamp independently, retains only finite, non-negative outcomes inside the configured freshness window, and recomputes the median from that fresh subset. A single recent ride cannot refresh a cohort made mostly of old rides; the minimum live sample count must be met by the fresh subset itself. Snapshot timestamps are borrowed only for an exact offer-ID, same-provider, same-zone match.

The selected H3 resolution is a driver preference and survives shift resets. A new shift clears the previous cell and dwell timer, then waits for a fresh GPS fix to establish the new shift's search area. Raw coordinates remain transient inputs to H3 bucketing and are not persisted.


## Goal-capped movement economics

The in-motion fallback comparison now caps both stay and move earning capacity at the remaining shift-goal gap. It therefore does not recommend driving to a stronger zone merely to earn beyond the driver's registered target. Derived fuel, wear, time, and advantage calculations are checked for finite results; overflow fails closed as NEEDS_DATA. Earning capacity is multiplied using a goal-capped operation, so very large but finite historical rates are bounded by the actual remaining goal without creating an intermediate overflow. The same fail-closed behavior applies when the shift-goal gap or required earning pace overflows.


## Observed offer-flow intelligence

The offer-flow engine groups complete decision snapshots by the driver's current, fresh H3 cell over a rolling 30-minute window. It reports ACCEPT / WAIT / SKIP counts, the share below the driver's configured profitability floors, medians of estimated net results, and the median gap between recorded decisions. A provider-qualified offer ID prevents cross-platform ID collisions while duplicate records for the same provider/offer are collapsed to the latest timestamp.

The UI labels this as recorded, complete offer decisions—not total demand or platform-wide supply. Sparse samples remain INSUFFICIENT, and the signal does not independently authorize repositioning. A movement recommendation still requires fresh location, route distance/time, vehicle costs, and the separate net-benefit comparison.


## Provider-scoped offer identity

A source offer ID is not globally unique across driver platforms. Snapshot persistence, idempotent enrichment, journal linking, retrospective outcome analysis, calibration, zone timestamp attribution, and short-window offer-flow deduplication use the normalized pair (provider, offer ID). Two platforms may therefore retain the same external ID without overwriting one another or making a correctly matched outcome ambiguous. Duplicate captures inside the same provider namespace remain idempotent or ambiguous according to the relevant contract.
