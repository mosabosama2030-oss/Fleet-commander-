# Unpaid Pickup Cost Guard

## Purpose

Calculate unpaid approach fuel, vehicle wear, and driver-time opportunity cost without allowing finite-but-extreme input values to produce Infinity in a spoken or displayed estimate.

## Behavior

- The engine validates the driver-entered approach distance and duration plus vehicle cost inputs.
- It calculates fuel, wear, combined operating cost, and time opportunity cost.
- Every derived value must remain finite.
- If any derived result is non-finite, the estimate is suppressed and `pickupEconomicsOverflow` is returned as a validation error.
- The decision remains `CONTINUE_TO_PICKUP`. A cost-estimation failure never tells the driver to abandon an already accepted pickup.
- No default, zero-cost fallback, or fabricated estimate is introduced.

## Validation

Focused tests cover overflow in fuel/wear and time-cost arithmetic, verify that no Infinity value is presented, and confirm that the accepted pickup continuation remains intact.
