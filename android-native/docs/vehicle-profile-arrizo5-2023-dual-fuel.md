# Arrizo 5 (2023) with Mitsubishi Lancer 1.8L Engine — Dual-Fuel Operating Profile

Status: DRIVER-CONFIRMED PLANNING PROFILE / DOCUMENTED, NOT YET WIRED INTO THE ANDROID RUNTIME

## Driver-confirmed vehicle facts
- Vehicle body/platform: Chery Arrizo 5.
- Model year: 2023.
- Installed replacement engine: Mitsubishi Lancer 1,800 cc (driver-reported).
- Current reported condition: running well (driver-reported; not an independent mechanical inspection).
- Fuel system: dual fuel (CNG + petrol).
- Exact engine code/family, donor model year, ECU, transmission compatibility, CNG kit specification, calibration, and changeover behavior: UNKNOWN.

## Driver-approved operating cost inputs
| Input | Value | Status and interpretation |
|---|---:|---|
| Blended fuel cost | EGP 1.50 / operating km | Driver-provided planning assumption; not independently measured. Applies to the combined CNG + petrol use. |
| Vehicle rental | EGP 500 / rental day | Driver-confirmed fixed daily charge. Deduct once per rental day/shift, never once per trip. |
| Maintenance and wear reserve | EGP 2.26 / operating km | PROPOSED placeholder from the earlier planning model; not validated from this vehicle's service records. |
| Shift length | 10 hours | Planning assumption from the stated 7:00–17:00 shift; change when the actual shift differs. |
| Driver payout target | EGP 2,000 / shift | Target is assumed to mean driver payout after platform fees and before vehicle operating costs. Confirm the fare basis in every offer. |

### Canonical planning arithmetic
For total operating distance D km (pickup approach + passenger trip + expected empty return):

- Fuel cost = D × 1.50 EGP.
- Maintenance/wear reserve = D × 2.26 EGP.
- Variable vehicle cost = D × (1.50 + 2.26) = D × 3.76 EGP.
- Daily rental = EGP 500, fixed once for the rental day.
- Total modeled vehicle cost for the day = (D × 3.76) + 500 EGP, before any other costs.
- Daily operating contribution = driver payout after platform fees − total modeled vehicle cost − other actual costs.

Do not multiply the EGP 500 rental by distance or subtract the full EGP 500 on every ride. For a 10-hour shift, EGP 50/hour is a planning allocation of the daily rental. A ride-level comparison may allocate EGP 50 × the ride's full-cycle hours, but the shift ledger must reconcile to exactly one EGP 500 daily charge across the whole shift. Include waiting/search time in the shift ledger; do not pretend ride-only time represents the entire rented day.

### Reference scenario (illustrative, not actual vehicle telemetry)
At 180 operating km in one shift:
- Fuel: 180 × 1.50 = EGP 270.00.
- Maintenance reserve: 180 × 2.26 = EGP 406.80.
- Rental: EGP 500.00.
- Total modeled vehicle cost: EGP 1,176.80.
- At EGP 2,000 driver payout after platform fees, modeled operating contribution = EGP 823.20 for the shift, or EGP 82.32/hour over 10 hours, before other costs not entered in the model and before valuing the driver's labor.

This is operating contribution, not final accounting profit. It excludes any unentered parking/tolls/fines/phone/data/financing/tax costs and does not add back the driver's labor. If EGP 2,000 means passenger-paid gross fare before platform fees, subtract the applicable platform fees before this calculation.

## Fuel measurement and fallback policy
- The EGP 1.50/km blended fuel value is the current user-authorized planning override for this vehicle. Use it as a combined cost-per-kilometre input; do not enter it in a litres/100 km or CNG m3/100 km field.
- CNG consumption in m3/100 km and petrol consumption in L/100 km remain UNKNOWN until measured separately on this exact engine conversion.
- CNG pump price was reported at EGP 15.50/m3 on 2026-12-24. This is a dated market input and must be refreshed before any future fuel-component analysis. Petrol price must also be refreshed at refuelling.
- When measured CNG and petrol data become available, calculate their costs independently and compare the resulting blended EGP/km against the EGP 1.50/km planning override. Do not silently replace the user-approved value; require an explicit profile update.
- Never convert cubic metres to litres or mix units.
- Do not use factory Arrizo 5 1.5L figures or generic Lancer 1.8L figures as substitutes for measured consumption on this converted dual-fuel vehicle.

## Runtime implementation policy
The current Android economics kernel accepts a liquid-fuel pair (L/100 km and EGP/L); it does not yet accept the approved blended EGP/km value as a first-class vehicle-profile field or store the EGP 500 daily rental. Therefore:
- This document records the approved planning inputs; it does not prove they are active in the installed Android app.
- Do not force EGP 1.50 into a litres/100 km or fuel-price field.
- Until code support is implemented and tested, the runtime must not claim its live offer recommendation has included these two values.
- The required implementation is a versioned vehicle profile with a blended fuel-cost-per-km override and a daily rental field, compatible encrypted-store migration, per-ride rental allocation, shift-level once-only rent deduction, UI binding, and regression tests.
- Preserve the legacy liquid-fuel fields for other vehicles and backward compatibility. For this converted car, the direct blended EGP/km input takes precedence when configured.

## Updated ride and shift decision policy (PROPOSED until runtime implementation)
The previous fixed floors of EGP 140 net/hour and EGP 6.50 net/km are superseded for this profile. They were not calibrated against the fixed EGP 500 daily rental and would distort decisions if treated as final thresholds.

1. Compute the full operating cycle: pickup approach + passenger trip + expected empty return, with cycle duration and all required inputs.
2. Compute driver payout using the selected fare basis. If the shown fare is already driver payout after platform fees, do not deduct platform commission again. If it is before fees, deduct the applicable fee once.
3. Subtract EGP 1.50 × full-cycle kilometres for blended fuel and EGP 2.26 × full-cycle kilometres for the provisional maintenance reserve.
4. Allocate the EGP 500 daily rent at shift level exactly once. For a 10-hour shift, EGP 50/hour is a temporary time allocation for ride comparison; reconcile all allocations to EGP 500 for the day.
5. ACCEPT only when the ride's estimated contribution after its variable costs and allocated rental is positive, and the projected shift payout pace can still meet the EGP 2,000 driver-payout target.
6. WAIT when the contribution is positive but the offer does not support the remaining target pace or a better current-zone opportunity is plausible.
7. SKIP when the fully costed contribution is zero or negative.
8. NEEDS_DATA when fare basis, pickup distance, trip distance, expected empty return, or cycle duration is missing or stale. Never replace an unknown value with zero.
9. Include waiting/search time in shift-level reporting and compare the actual accumulated payout against the remaining target divided by remaining shift hours. Do not judge a full shift using ride-only minutes.
10. Never auto-accept, auto-reject, or cancel a ride; the result is advisory and the driver remains the decision-maker.

The EGP 1.50/km fuel input and EGP 500/day rental are driver-approved planning values. The EGP 2.26/km maintenance reserve is still only PROPOSED. Review all inputs against at least 30 completed, cost-complete rides across Uber and DiDi before describing the thresholds as calibrated.

## Required calibration procedure
1. Record the installed engine code stamped on the engine block or in valid service/registration documents; record donor model/year if known.
2. Record the transmission, ECU, CNG conversion-kit type, and whether the system starts on petrol before switching to CNG.
3. For a representative operating window, record the odometer and refill CNG to automatic shutoff; capture the exact m3 dispensed.
4. Record petrol consumed/refilled independently over the same window; do not infer petrol use from the dashboard gauge alone.
5. Repeat over at least three representative windows, including typical Cairo traffic and air-conditioning use.
6. Save observation date, distance, m3, litres, prices, route mix, and fuel mode.
7. Calculate measured blended fuel cost per kilometre and compare with the current EGP 1.50/km planning value.
8. Keep daily rental separate from fuel and per-kilometre maintenance costs.

## Implementation gap
This profile is not yet a live Android setting. The Android data model and UnifiedRideEconomicsEngine currently expose only fuelConsumptionLitersPer100Km and fuelPriceEgpPerLiter. A follow-up implementation must add the versioned blended-fuel and daily-rental inputs, backwards-compatible encrypted-store migration, canonical economics support, ride-level rental allocation, shift-level rent reconciliation, UI inputs, provenance/freshness, and tests before these values can affect live offer recommendations.
