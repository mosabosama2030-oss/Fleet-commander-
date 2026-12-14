# Adaptive Zone Performance Intelligence

## Status and scope

This layer is a deterministic, offline retrospective engine. It learns only from manually confirmed completed rides that include both a stable coarse area key and the driver's recorded search/wait time before accepting the ride.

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

The hourly metric includes only the wait explicitly recorded before that accepted ride plus the duration entered for the completed ride. It does not include unrecorded waiting, repositioning, breaks, or unrelated deadhead travel. Therefore it is an observed sample, not a full-shift profit forecast.

## Live guidance contract

The engine emits an InMotionZoneEstimate only when:

- At least five eligible completed samples exist.
- The newest sample is not in the future and is no older than 15 minutes by default.
- Both median profitability rates are finite and non-negative.

The live decision engine still applies its own phase, GPS freshness, shift-time, remaining-kilometre, vehicle-cost, and reposition-cost gates. The driver must supply/confirm current area, alternative area when not using the best evidence-backed alternative, and route distance/time. No repositioning or ride acceptance occurs automatically.

## Persistence and migration

Driver operation storage format v4 adds nullable zone metadata to each ride. Versions 1–3 decode with both fields as null; existing ride history is retained without being retroactively assigned to a zone. The existing Android Keystore AES-GCM encrypted file remains the storage boundary.

## Not yet verified / next integration boundary

Automatic H3 cell generation and live demand heat-map ingestion are not implemented by this layer. Until a dedicated coarse-cell adapter is added and verified on-device, the zone key is entered by the driver (or supplied by a future trusted adapter). Route distance/time also remain explicit inputs; no routing provider is assumed.
