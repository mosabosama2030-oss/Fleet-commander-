# Arrizo 5 (2023) with Mitsubishi Lancer 1.8L Engine — Dual-Fuel Operating Profile

Status: DRIVER-CONFIRMED PROFILE / V9 RENTAL INTERVAL + V7 GPS PHASE INTEGRATION ADDED ON OPEN PR BRANCH; FINAL CI PENDING; PHYSICAL PHONE NOT TESTED

## Driver-confirmed vehicle facts
- Vehicle body/platform: Chery Arrizo 5.
- Model year: 2023.
- Installed replacement engine: Mitsubishi Lancer 1,800 cc (driver-reported).
- Current reported condition: running well (driver-reported; not an independent mechanical inspection).
- Fuel system: dual fuel (CNG + petrol).
- Exact engine code/family, donor model year, ECU, transmission compatibility, CNG kit specification, calibration, and changeover behavior: UNKNOWN.

## Captain-confirmed shift economics and vehicle inputs

**Source of captain policy:** Human Director's in-app message dated **14 Dec 2026, 23:19**. These are personal shift inputs, not universal defaults.

| Input | Value | Status / interpretation |
|---|---:|---|
| Net shift target | EGP 1,000 | VERIFIED |
| Rental | EGP 500 / shift | VERIFIED |
| Fuel allowance | EGP 250 / shift | VERIFIED; whether it includes CNG and petrol together is UNKNOWN |
| Shift duration | 8 hours / 480 minutes | VERIFIED |
| Maximum shift distance | 200 km | VERIFIED |
| Offer net floor | EGP 10 / operating km | VERIFIED; applies to pickup + passenger trip + expected empty return |

Derived planning figures (not independent captain statements):
- EGP 1,750 before platform commission = EGP 1,000 net target + EGP 500 rental + EGP 250 fuel allowance.
- EGP 218.75/hour = EGP 1,750 ÷ 8 hours.
- EGP 8.75/km = EGP 1,750 ÷ 200 km.

The derived EGP 1,750 is a pre-commission shift-revenue planning baseline, not a final gross-fare target: platform fees and unmeasured maintenance/other costs are not included. The derived EGP 8.75/km is not a substitute for the separately confirmed EGP 10/km net offer floor.

### Confirmed platform charges

- **Uber:** EGP 100 for every 10 completed rides (**VERIFIED**). EGP 10/ride is only a straight-line allocation (**DERIVED**); whether settlement is per driver account or per vehicle is UNKNOWN.
- **DiDi:** 8% + a variable EGP 8–16 charge (**VERIFIED**). The exact time windows/conditions selecting the fixed charge are **PROPOSED / UNKNOWN** and must not be inferred.
- **Careem, inDrive and other platforms:** no approved commission rule is available in this policy. Do not use a generic percentage.

### Vehicle-specific verified and unverified facts

- Vehicle platform: Chery Arrizo 5, model year 2023; replacement Mitsubishi Lancer 1,800 cc engine and dual CNG + petrol operation are driver-reported.
- Engine code, donor year, gearbox/ECU compatibility, CNG kit, exact consumption and petrol/CNG switching behavior remain UNKNOWN.
- EGP 250/shift is the confirmed fuel allowance. Its coverage of both fuels is UNKNOWN; do not treat it as a measured per-kilometre cost.
- **PROPOSED:** EGP 1.50 per operating km as a blended CNG + petrol cost. It is not a confirmed or measured value and must not be prefilled as an approved vehicle cost.
- **PROPOSED:** EGP 800 for a full-day rental. It is not a driver-confirmed rental mode and must not be treated as active.
- **PROPOSED:** EGP 2.26/km maintenance/wear reserve until verified by complete service-cost and distance records.

No example contribution/profit calculation is presented because the unmeasured vehicle costs and the CNG coverage of the fuel allowance are not sufficiently known.

## Fuel measurement and fallback policy

- Keep the captain's EGP 250/shift fuel allowance as a shift budget with source provenance. Whether it includes both CNG and petrol is UNKNOWN.
- CNG consumption in m³/100 km and petrol consumption in L/100 km remain UNKNOWN until measured independently on this exact engine conversion.
- EGP 1.50/km blended fuel remains a **PROPOSED** alternative only. Do not prefill it, infer it from fuel prices, or silently turn it into an approved rate.
- Measure CNG and petrol quantities/prices independently; never convert cubic metres to litres or substitute factory Arrizo 5 / generic Lancer consumption figures.
- If an offer requires an unavailable fuel cost or a reliable allocation from the EGP 250 shift allowance cannot be established, return NEEDS_DATA rather than inventing a zero or a per-kilometre rate.

## Runtime implementation state — branch only

The following implementation has been added to this PR branch; it is not yet in `main`, is not merged, and is not yet validated on a physical device:
- `VehicleOperatingProfile` now supports a direct blended fuel-cost input (EGP/km), the two alternative rent amounts, a selected `PER_SHIFT` / `FULL_DAY` mode, and explicit period coverage minutes.
- Encrypted Driver Operations storage is upgraded to V9. V7 appends the blended-fuel/rental profile and decision-snapshot extension; V8 appends rental periods; V9 appends optional activity start/end timestamps. Legacy V1–V8 activity records remain readable as duration-only entries and are never assigned invented historical times. Driving telemetry storage is separately upgraded to V7 to persist the current phase start and its GPS-gap baseline; V2–V6 snapshots remain readable without invented phase times.
- `UnifiedRideEconomicsEngine` accepts direct blended fuel cost and an allocated rental share; legacy liquid-fuel inputs remain supported when no blended value is configured.
- The offer and shift decision adapters pass the two new cost inputs through the same deterministic kernel.
- Compose vehicle settings expose the blended EGP/km value, mutually exclusive rent modes, actual coverage-minute inputs, and a preview of the selected EGP/minute rental rate.
- The Shift screen includes a local encrypted rental-period ledger. Each period freezes one selected mode/amount/coverage; activities are recorded as exclusive minute buckets for pickup, passenger ride, empty return, repositioning, search/wait, and idle/unused time. A period cannot close until activity minutes equal covered minutes and its allocations reconcile to one selected charge. Incorrect activities can be removed only while the period remains open.
- The Shift screen also includes a read-only maintenance calibration from completed actual rides (median, mean and quartiles; at least five eligible samples). The vehicle profile changes only after the driver explicitly presses the adoption action.
- Live offer evaluation allocates only the selected period's time share to the full ride cycle: pickup approach + passenger trip + empty return. Pickup, ride and return durations are separate, and missing duration blocks the rental-adjusted recommendation. Movement/reposition cost also uses the selected rental cost per minute.
- The in-motion candidate adapter now applies the same blended fuel override and rental-per-minute amount to pickup approach + passenger ride + empty return; it requires a sourced pickup ETA and reports the estimated fuel/rental breakdown.
- Unpaid pickup movement reports fuel/wear, time, and rental cost separately. Direct blended-fuel profiles keep legacy litre/price values null instead of inventing liquid-fuel telemetry.
- Empty-search costing uses the direct blended EGP/km input without inventing a litres or m³ value.
- Decision snapshots preserve the blended fuel input and allocated rent share. The approved values are not sent to an LLM for calculation.

Safety boundaries:
- The existing legacy liquid-fuel fields remain intact for other vehicles and old encrypted records.
- Do not enter EGP 1.50/km into a litres/100 km or fuel-price field.
- The captain's standard shift coverage is 480 minutes. Any different paid interval must be entered explicitly; missing coverage produces NEEDS_DATA for rental-adjusted advice. No full-day coverage is configured.
- The rental-period ledger stores timed, non-overlapping intervals. Manual entries now require start/end offsets from rental-period start; GPS foreground-service phase changes automatically append pickup, passenger, empty-return, reposition, and search/wait intervals with deterministic IDs, so retries are idempotent. The driver still records idle/unused periods manually to complete the coverage. Timed intervals cannot overlap, cannot exceed the paid coverage, and duration must match start/end. Legacy duration-only entries are preserved, but cannot be mixed with timed entries in one period until corrected/re-entered. Period close still requires exact minute and EGP reconciliation to one selected rental amount.
- The EGP 2.26/km maintenance reserve remains a proposed profile input; this PR does not establish it as a measured cost.
- DEC-03 now records the driver-approved personal vehicle inputs only. Global profitability thresholds, platform fare rules, commission assumptions and universal financial policies remain BLOCKED pending separate Human Director approval.
- PR Draft, Android CI and device validation must pass before these values are described as live in a released app.

## Updated ride and shift decision policy (PROPOSED, implemented on this unmerged branch)
The Safety boundaries:
- The existing legacy liquid-fuel fields remain intact for other vehicles and old encrypted records.
- EGP 1.50/km is PROPOSED only; it is not a user-approved or measured default. Keep the blended-cost input blank unless explicitly configured as a clearly identified assumption.
- The standard captain shift is 8 hours / 480 minutes. Do not assume a 10-hour shift or a 24-hour full day. Use 480 minutes for the captain's standard shift unless the captain explicitly records a different covered interval for a particular session.
- EGP 800/full-day rental is PROPOSED and must not appear as an approved mode/default. A full-day amount and coverage remain unconfigured until the captain confirms them.
- The rental-period ledger stores timed, non-overlapping intervals. Manual entries require start/end offsets from rental-period start; GPS foreground-service phase changes append pickup, passenger, empty-return, reposition, and search/wait intervals with deterministic IDs. The driver still records idle/unused periods manually. Timed intervals cannot overlap, exceed paid coverage, or mismatch duration/window; legacy duration-only entries cannot be mixed with timed entries until corrected/re-entered.
- The EGP 2.26/km maintenance reserve remains PROPOSED; this PR does not establish it as a measured cost.
- The verified EGP 1,000 net shift target, EGP 500 shift rent, EGP 250 fuel allowance, 480-minute shift, 200-km cap and EGP 10/km net floor must be distinguished from any proposed rates.
- No financial value may be invented by an LLM. The deterministic ca## Captain ride and shift decision policy — inputs verified; runtime activation still subject to tests

1. Maintain the captain's shift target as **EGP 1,000 net** over an **8-hour / 480-minute** shift, with **EGP 500** rent and **EGP 250** fuel allowance. Whether the fuel allowance covers CNG plus petrol remains UNKNOWN.
2. The derived EGP 1,750 before platform commission, EGP 218.75/hour and EGP 8.75/km are planning arithmetic only. Do not confuse them with net earnings or an offer-level net floor; commission and unmeasured vehicle costs remain additional.
3. The confirmed offer floor is **EGP 10 net per total operating kilometre**. Total operating kilometres include pickup approach + passenger trip + expected empty return. The shift distance ceiling is **200 km**; when the remaining shift budget is unknown or exceeded, do not recommend ACCEPT.
4. Calculate payout using the explicit fare basis. Deduct the applicable platform charge once only:
   - Uber: EGP 100 per 10 completed rides; EGP 10/ride is a derived allocation, not a separate commission promise.
   - DiDi: 8% + EGP 8–16 variable charge. The fixed-fee selection rule remains UNKNOWN/PROPOSED; do not infer a time band.
   - Other platforms have no approved schedule and must return NEEDS_DATA / POLICY_UNAVAILABLE rather than a generic deduction.
5. Allocate the EGP 500 shift rental once over the confirmed 480-minute coverage; never deduct the complete amount on every ride. Missing time or a non-standard coverage interval needs a sourced value.
6. The EGP 250 fuel amount is a shift allowance, not a measured EGP/km rate. Do not combine it with a guessed CNG coverage split. The EGP 1.50/km blended rate remains PROPOSED; EGP 800/full-day rent remains PROPOSED. The EGP 2.26/km wear reserve remains PROPOSED.
7. ACCEPT / WAIT / SKIP outputs are advice only. Use NEEDS_DATA whenever fare basis, platform fee, a required route/time leg or cost source is missing. Never substitute zero for UNKNOWN.
8. No auto-accept, auto-reject, cancellation, navigation or vehicle control is permitted. The captain confirms all ride actions.

The values above are verified as human inputs, but that does not prove every runtime adapter applies them yet. Unit tests, exact-head CI and device acceptance remain required before claiming operational activation.

nd in-motion cost output on a physical Android device.
- The V9 period ledger reconciles timed pickup/ride/return/reposition/search/wait/idle intervals to exactly one selected charge. Foreground-service phase transitions now automatically record GPS-bounded activity intervals; idle periods and GPS-gap intervals remain manual reconciliation items. Test service interruption, re-selection after a GPS gap, manual overlap rejection, and period close on an emulator and physical phone.
- The actual ## Required calibration procedure

1. Record the installed engine code stamped on the engine block or in valid service/registration documents; record donor model/year if known.
2. Record the transmission, ECU, CNG conversion-kit type, and whether the system starts on petrol before switching to CNG.
3. For a representative operating window, record odometer and CNG refill quantity in m³; record petrol litres independently over the same window.
4. Retain the EGP 250/shift allowance as a captain-reported shift budget. Confirm whether it includes both fuels before allocating it between CNG and petrol.
5. Repeat over representative windows including Cairo traffic and air-conditioning use. Save observation date, distance, quantities, prices, route mix and fuel mode.
6. Compute measured blended EGP/km only from observed quantities and prices. Compare it with the EGP 1.50/km **PROPOSED** planning hypothesis; do not use that hypothesis as a default.
7. Keep the EGP 500 shift rent separate from the fuel allowance and per-kilometre maintenance costs. Do not activate the EGP 800/full-day proposal until explicitly confirmed.
8. Replace the EGP 2.26/km proposed maintenance reserve only with a value supported by complete service-cost and odometer records and an explicit approval.

tance floors. Those figures are not approved inputs for this converted dual-fuel vehicle and must not be combined with this profile or treated as active.
- Keep PR #182 and PR #183 unmerged until their overlapping documentation is reconciled by the Human Director. This document does not authorize merging either PR.
- The EGP 2.26/km maintenance/wear reserve, EGP 1.50/km blended fuel rate and EGP 800/full-day rent remain PROPOSED. The captain's EGP 1,000 shift target is confirmed NET; each offer still requires an explicit gross-versus-driver-payout fare basis before commission is applied.
- Runtime implementation has been added to this unmerged PR branch and remains NOT VALIDATED on a physical phone. The current implementation includes V8 ledger persistence and emulator smoke tests, but this does not mean it is present on main or in a released APK.
