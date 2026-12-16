# Decision Snapshot Contract

## Purpose

Define the immutable structured record needed to compare the recommendation shown for a specific offer with a later manually confirmed ride outcome.

## Included in this phase

- A typed snapshot captures the exact offer identifier, provider, capture timestamp, recommendation, estimate outputs, decision inputs, and available input provenance.
- Validation rejects blank or oversized offer identifiers, invalid timestamps, and non-finite numeric values.
- Outcome comparison requires a completed ride, an exact source-offer ID match, exactly one matching snapshot, a non-null estimated net, and a complete actual-net calculation.
- Positive variance means actual operating net exceeded the captured estimate; negative variance means the estimate was higher than actual net.
- Unit tests cover capture, validation, exact matching, duplicate matches, skipped rides, missing estimates, and incomplete outcomes.
- Android Native CI is enabled for this branch.

## Explicit limits

This phase adds the domain contract and deterministic comparison only. It does **not** yet persist snapshots, capture them automatically from the live Compose panel, alter recommendations, or update vehicle assumptions. A later persistence/UI phase must store snapshots in the existing encrypted Driver Operations store with a versioned, backward-compatible migration before the comparison can be used across app restarts.

No raw notification text, pickup/drop-off addresses, coordinates, or LLM content is included. No network calls, cloud synchronization, automatic ride actions, inferred zones, or autonomous calibration are introduced.

## Verification status

CI results are not claimed until GitHub Actions completes for the exact branch head. Physical-device behavior remains unverified.
