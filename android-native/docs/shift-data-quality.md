# Shift Data Quality & Readiness

The quality analyzer reports **input completeness**, not a probability of correctness,
not a confidence interval, and not a promise of profit.

## Required fields

The analyzer checks the same required economic inputs as the shift engine:
fare, fare basis, pickup distance, paid-trip distance, empty-return distance,
duration, vehicle fuel consumption, fuel price, maintenance cost, other costs,
and both profitability targets. Commission is additionally required only when
the driver selects gross-before-platform-fee fare basis.

## Readiness

- BLOCKED: one or more required values are missing/invalid, or the decision engine
  did not produce a ready recommendation.
- READY_FOR_DRIVER_REVIEW: all required inputs passed engine validation. The
  driver must still verify that the offer is current and accurately represented.

## Caveats

Caveats explain manual overrides, ambiguous notification distance, manual duration,
and the operational nature of empty-return assumptions. They are deliberately
shown alongside the completeness percentage so that complete inputs are not
mistaken for verified platform data.

No automatic learning, LLM call, cloud transmission, or ride action is involved.
