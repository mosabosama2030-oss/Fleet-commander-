# Unpaid Pickup Cost Guard

## Purpose

Calculate unpaid approach blended/legacy fuel, vehicle wear, driver-time opportunity cost, and the selected rental time share without allowing finite-but-extreme input values to produce Infinity in a spoken or displayed estimate.

## Behavior

- The engine validates the driver-entered approach distance and duration plus vehicle cost inputs.
- It calculates fuel, wear, time opportunity cost, and the selected rental-period share independently.
- Direct blended fuel uses distance × EGP/km and leaves liquid litres null; legacy profiles continue to use L/100 km × EGP/L.
- Rental cost uses the selected shift/full-day EGP/minute rate × confirmed approach minutes. Missing selected-mode coverage blocks the vehicle cost estimate rather than assuming a duration.
- The spoken breakdown reports fuel/wear, time, and rental separately; the overall movement total includes all applicable components.
- Foreground GPS phase durations can be recorded in the rental-period ledger at phase transitions; a phase crossing a GPS gap is not auto-billed and requires manual reconciliation.
- Every derived value must remain finite.
- If any derived result is non-finite, the estimate is suppressed and `pickupEconomicsOverflow` is returned as a validation error.
- The decision remains `CONTINUE_TO_PICKUP`. A cost-estimation failure never tells the driver to abandon an already accepted pickup.
- No default, zero-cost fallback, or fabricated estimate is introduced.

## Validation

Focused tests cover overflow in fuel/wear and time-cost arithmetic, verify that no Infinity value is presented, and confirm that the accepted pickup continuation remains intact.
