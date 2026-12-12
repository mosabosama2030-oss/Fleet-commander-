# Snapshot-linked outcome calibration

## Purpose
Add a deterministic retrospective calibration path comparing the exact estimate captured for a live offer with its later manually recorded outcome.

## Matching and exclusions
- Completed rides only.
- sourceOfferId must exactly match one stored decision snapshot.
- The snapshot provider token must match the ride-journal provider.
- The captured estimated net and fully computable actual net must both exist.
- Unlinked, missing, duplicate/ambiguous, provider-mismatched, missing-estimate, and incomplete-actual records are counted separately and excluded.

## Metrics
Per provider: sample count, median and mean signed residual (actual minus captured estimate), mean absolute error, overestimated count, and underestimated count.

## Safety
Offline and deterministic. The engine does not modify live recommendations, vehicle assumptions, profitability thresholds, or stored records. It does not invoke network services or LLMs. The existing manually-entered estimate calibration remains separate.
