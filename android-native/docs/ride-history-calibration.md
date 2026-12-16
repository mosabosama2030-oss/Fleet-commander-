# Ride History Calibration

## Purpose

Compare estimated net earnings from a previously assessed offer with actual net earnings
entered in the encrypted local ride journal after completion.

## Eligibility

A comparison is included only when:
- The record status is COMPLETED.
- Estimated net is present and finite.
- Actual driver payout, fuel, maintenance, and other costs are all present so actual net
  can be calculated.

Skipped, cancelled, partial, or estimate-less records do not train or influence this report.

## Metrics

For each provider:
- Residual = actual net - estimated net.
- Median residual is the robust informational correction candidate.
- Mean residual shows average directional bias.
- Mean and median absolute error show typical error magnitude.
- Overestimated and underestimated counts show directional misses.
- Evidence level is based on sample count only (not a formal confidence interval).

A negative correction candidate means historic estimates tended to overstate net; a positive
candidate means they tended to understate it. It is a human-review hint only.

## Safety

- Entirely offline and deterministic.
- Reads the existing encrypted DriverOperationsStore ride history.
- Does not mutate saved vehicle profile, profitability thresholds, ride history, or live decisions.
- No LLM, Groq, Gemini, network, or background learning calls.
- A correction candidate is withheld until at least five eligible completed comparisons exist.
