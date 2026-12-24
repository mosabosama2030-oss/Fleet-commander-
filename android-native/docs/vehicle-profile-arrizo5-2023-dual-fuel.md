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
| Vehicle rental | EGP 500 / rental period | VERIFIED amount supplied by driver; billing period is UNKNOWN. Treating it as a daily charge is an INFERRED planning assumption only, pending confirmation. Charge once per confirmed billing period, never per trip. |
| Maintenance and wear reserve | EGP 2.26 / operating km | PROPOSED placeholder from the earlier planning model; not validated from this vehicle's service records. |
| Reference shift length | 10 hours (600 minutes) | PROPOSED only for the previously specified 7:00–17:00 shift; every new shift must use its actual planned duration. It is not a permanent vehicle setting. |
| Driver payout target | EGP 2,000 / shift | Target is assumed to mean driver payout after platform fees and before vehicle operating costs. Confirm the fare basis in every offer. |

### Canonical planning arithmetic
For total operating distance D km (pickup approach + passenger trip + expected empty return):

- Fuel cost = D × 1.50 EGP.
- Maintenance/wear reserve = D × 2.26 EGP.
- Variable vehicle cost = D × (1.50 + 2.26) = D × 3.76 EGP.
- Vehicle rental = EGP 500 per billing period; the actual billing period (day, shift, or another period) is UNKNOWN.
- For the daily planning scenario only, assume one rental period equals one day and charge EGP 500 once.
- Under that daily assumption, modeled vehicle cost = (D × 3.76) + 500 EGP, before any other costs.
- Under that same assumption, operating contribution = driver payout after platform fees − modeled vehicle cost − other actual costs.

Do not multiply EGP 500 by distance or deduct the full amount on every ride. The amount is confirmed, but its billing period is UNKNOWN. For the worked daily scenario only, the model INFERRED that EGP 500 is charged once per rental day; confirm the actual period before runtime activation. If the period is daily and the previously specified 10-hour (600-minute) 7:00–17:00 shift consumes that full period, EGP 50 per elapsed shift hour is an illustrative allocation. For another shift or billing period, allocate by the actual confirmed period duration: EGP 500 ÷ period minutes × 60. This per-ride time allocation is PROPOSED and must reconcile to exactly one EGP 500 charge per billing period, including search/wait time. If billing period or its duration is unknown, return NEEDS_DATA for a rental-adjusted offer comparison.

### Reference scenario (illustrative, not actual vehicle telemetry)
At 180 operating km in one shift, assuming for illustration that EGP 500 is charged once for that rental day:
- Fuel: 180 × 1.50 = EGP 270.00.
- Maintenance reserve: 180 × 2.26 = EGP 406.80.
- Assumed daily rental: EGP 500.00.
- Total modeled vehicle cost under the daily-rental assumption: EGP 1,176.80.
- At EGP 2,000 driver payout after platform fees, modeled operating contribution under that assumption = EGP 823.20 for the shift, or EGP 82.32/hour over 10 hours, before other costs not entered in the model and before valuing the driver's labor.

This is operating contribution, not final accounting profit. It excludes any unentered parking/tolls/fines/phone/data/financing/tax costs and does not add back the driver's labor. If EGP 2,000 means passenger-paid gross fare before platform fees, subtract the applicable platform fees before this calculation.

## Fuel measurement and fallback policy
- The EGP 1.50/km blended fuel value is the current user-authorized planning override for this vehicle. Use it as a combined cost-per-kilometre input; do not enter it in a litres/100 km or CNG m3/100 km field.
- CNG consumption in m3/100 km and petrol consumption in L/100 km remain UNKNOWN until measured separately on this exact engine conversion.
- CNG pump price was reported at EGP 15.50/m3 on 2026-12-24. This is a dated market input and must be refreshed before any future fuel-component analysis. Petrol price must also be refreshed at refuelling.
- When measured CNG and petrol data become available, calculate their costs independently and compare the resulting blended EGP/km against the EGP 1.50/km planning override. Do not silently replace the user-approved value; require an explicit profile update.
- Never convert cubic metres to litres or mix units.
- Do not use factory Arrizo 5 1.5L figures or generic Lancer 1.8L figures as substitutes for measured consumption on this converted dual-fuel vehicle.

## Runtime implementation policy
The current Android economics kernel accepts a liquid-fuel pair (L/100 km and EGP/L); it does not yet accept the approved blended EGP/km value as a first-class vehicle-profile field or store the EGP 500 rental amount and its confirmed billing-period metadata. Therefore:
- This document records the approved planning inputs; it does not prove they are active in the installed Android app.
- Do not force EGP 1.50 into a litres/100 km or fuel-price field.
- Until code support is implemented and tested, the runtime must not claim its live offer recommendation has included these two values.
- The required implementation is a versioned vehicle profile with a blended fuel-cost-per-km override and a rental-amount field with explicit billing-period metadata, compatible encrypted-store migration, per-ride rental allocation, billing-period-level once-only rent deduction, UI binding, and regression tests.
- Preserve the legacy liquid-fuel fields for other vehicles and backward compatibility. For this converted car, the direct blended EGP/km input takes precedence when configured.

## Updated ride and shift decision policy (PROPOSED until runtime implementation)
The previous fixed floors of EGP 140 net/hour and EGP 6.50 net/km are superseded for this profile. They were not calibrated against the EGP 500 rental amount with its billing period still unknown and would distort decisions if treated as final thresholds.

1. Compute the full operating cycle: pickup approach + passenger trip + expected empty return, with cycle duration and all required inputs.
2. Compute driver payout using the selected fare basis. If the shown fare is already driver payout after platform fees, do not deduct platform commission again. If it is before fees, deduct the applicable fee once.
3. Subtract EGP 1.50 × full-cycle kilometres for blended fuel and EGP 2.26 × full-cycle kilometres for the provisional maintenance reserve.
4. Deduct EGP 500 exactly once per confirmed rental billing period. For offer comparison, use a time allocation based on that period's actual planned duration. EGP 50/hour is valid only under the provisional assumption that the charge is daily and the period lasts 10 hours (7:00–17:00). If billing period/duration is unknown, return NEEDS_DATA rather than using a hard-coded hourly amount. All ride allocations plus idle/search time must reconcile to one EGP 500 charge per billing period.
5. ACCEPT only when the ride's estimated contribution after its variable costs and allocated rental is positive, and the projected shift payout pace can still meet the EGP 2,000 driver-payout target.
6. WAIT when the contribution is positive but the offer does not support the remaining target pace or a better current-zone opportunity is plausible.
7. SKIP when the fully costed contribution is zero or negative.
8. NEEDS_DATA when fare basis, pickup distance, trip distance, expected empty return, or cycle duration is missing or stale. Never replace an unknown value with zero.
9. Include waiting/search time in shift-level reporting and compare the actual accumulated payout against the remaining target divided by remaining shift hours. Do not judge a full shift using ride-only minutes.
10. Never auto-accept, auto-reject, or cancel a ride; the result is advisory and the driver remains the decision-maker.

The EGP 1.50/km fuel input and EGP 500 rental amount are driver-approved values; the rental billing period remains UNKNOWN, and daily treatment is only an INFERRED planning assumption. The EGP 2.26/km maintenance reserve is still only PROPOSED. Review all inputs against at least 30 completed, cost-complete rides across Uber and DiDi before describing the thresholds as calibrated.

## Required calibration procedure
1. Record the installed engine code stamped on the engine block or in valid service/registration documents; record donor model/year if known.
2. Record the transmission, ECU, CNG conversion-kit type, and whether the system starts on petrol before switching to CNG.
3. For a representative operating window, record the odometer and refill CNG to automatic shutoff; capture the exact m3 dispensed.
4. Record petrol consumed/refilled independently over the same window; do not infer petrol use from the dashboard gauge alone.
5. Repeat over at least three representative windows, including typical Cairo traffic and air-conditioning use.
6. Save observation date, distance, m3, litres, prices, route mix, and fuel mode.
7. Calculate measured blended fuel cost per kilometre and compare with the current EGP 1.50/km planning value.
8. Keep the rental amount and its billing-period metadata separate from fuel and per-kilometre maintenance costs.

## Implementation gap
This profile is not yet a live Android setting. The Android data model and UnifiedRideEconomicsEngine currently expose only fuelConsumptionLitersPer100Km and fuelPriceEgpPerLiter. A follow-up implementation must add the versioned blended-fuel and daily-rental inputs, backwards-compatible encrypted-store migration, canonical economics support, ride-level rental allocation, shift-level rent reconciliation, UI inputs, provenance/freshness, and tests before these values can affect live offer recommendations.


## Conflict control and source of truth
- This driver-specific profile is the controlling specification for this exact vehicle: Arrizo 5 (2023), replacement Mitsubishi Lancer 1.8L engine, dual CNG + petrol, blended fuel cost EGP 1.50/km, and rental amount EGP 500; rental billing period UNKNOWN (daily planning assumption only).
- PR #182 contains an older, conflicting profile based on a proposed CNG consumption of 8.0 m³/100 km, a derived CNG-only fuel cost, and different per-kilometre/per-minute acceptance floors. Those figures are not approved inputs for this converted dual-fuel vehicle and must not be combined with this profile or treated as active.
- Keep PR #182 and PR #183 unmerged until their overlapping documentation is reconciled by the Human Director. This document does not authorize merging either PR.
- The EGP 2.26/km maintenance/wear reserve remains PROPOSED. The EGP 2,000 shift target is provisionally interpreted as driver payout after platform fees; the fare basis must still be confirmed in the offer/shift record.
- Runtime status remains NOT IMPLEMENTED / NOT TESTED. This document change alone does not activate the values in the Android offer engine, shift engine, or in-motion cost engine.
