# Arrizo 5 (2023) with Mitsubishi Lancer 1.8L Engine — Dual-Fuel Operating Profile

Status: DRIVER-CONFIRMED PROFILE / V9 RENTAL INTERVAL + V7 GPS PHASE INTEGRATION ADDED ON OPEN PR BRANCH; FINAL CI PENDING; PHYSICAL PHONE NOT TESTED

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
| Vehicle rental — one shift | EGP 500 / shift | VERIFIED — driver-confirmed charge for one shift. Deduct once per shift, never per trip. |
| Vehicle rental — full day | EGP 800 / full day | VERIFIED — driver-confirmed alternative charge for a full day. It replaces the per-shift charge for that full-day rental period; do not add EGP 500 on top of EGP 800. |
| Maintenance and wear reserve | EGP 2.26 / operating km | PROPOSED placeholder from the earlier planning model; not validated from this vehicle's service records. |
| Reference shift length | 10 hours (600 minutes) | PROPOSED only for the previously specified 7:00–17:00 shift; every new shift must use its actual planned duration. It is not a permanent vehicle setting. |
| Shift income target | EGP 2,000 / shift | Driver-stated gross target; whether it means passenger-paid fare, platform payout before costs, or another basis is UNKNOWN. Do not treat it as net driver payout or use it as a per-hour acceptance threshold until the basis is explicitly confirmed. |

### Canonical planning arithmetic
For total operating distance D km (pickup approach + passenger trip + expected empty return):

- Fuel cost = D × 1.50 EGP.
- Maintenance/wear reserve = D × 2.26 EGP.
- Variable vehicle cost = D × (1.50 + 2.26) = D × 3.76 EGP.
- Shift rental = EGP 500 once per shift, OR full-day rental = EGP 800 once for the full day.
- These are alternative rental modes, not additive charges. When the full-day amount is paid, do not add EGP 500 per shift on top of it.
- For one 10-hour shift, modeled vehicle cost = (D × 3.76) + 500 EGP, before other costs.
- For a full-day rental, modeled vehicle cost = (D × 3.76) + 800 EGP, before other costs.
- The actual clock duration covered by a full-day rental is UNKNOWN; do not convert EGP 800 into an hourly or per-ride allocation until the covered start/end times are supplied.
- Operating contribution = driver payout after platform fees − selected rental-mode vehicle cost − other actual costs.

Do not multiply either rental amount by distance or deduct the full rental on every ride. Select exactly one mode for the operating period: (A) EGP 500 for one shift, or (B) EGP 800 for a full day. Mode B replaces Mode A; it is not EGP 800 + EGP 500 per shift. For ride-level comparison, allocate the selected amount over the actual time covered by that selected shift/day, including search and waiting time. The 10-hour 7:00–17:00 reference shift may use EGP 50/hour only when the EGP 500 shift charge covers that exact 10-hour shift. The full-day period's covered hours are UNKNOWN; do not assume 24 hours or another duration. If mode or covered duration is unknown, return NEEDS_DATA for rental-adjusted offer comparison. All ride allocations plus idle/search time must reconcile exactly once to the selected EGP 500 shift charge or EGP 800 full-day charge.

### Reference scenario (illustrative, not actual vehicle telemetry)
At 180 operating km, using EGP 500 for one shift or EGP 800 for a full-day rental as two separate alternatives:
- Fuel: 180 × 1.50 = EGP 270.00.
- Maintenance reserve: 180 × 2.26 = EGP 406.80.
- One-shift option: rental EGP 500.00; total modeled vehicle cost EGP 1,176.80; operating contribution from EGP 2,000 driver payout = EGP 823.20 for that 10-hour shift, or EGP 82.32/hour, before unentered costs and driver labour.
- Full-day option: rental EGP 800.00; total modeled vehicle cost EGP 1,476.80; operating contribution from the same EGP 2,000 driver payout = EGP 523.20 for the full-day rental period, before unentered costs and driver labour. Full-day hourly contribution is not calculated because the full-day covered duration is UNKNOWN.

This is operating contribution, not final accounting profit. It excludes any unentered parking/tolls/fines/phone/data/financing/tax costs and does not add back the driver's labor. If EGP 2,000 means passenger-paid gross fare before platform fees, subtract the applicable platform fees before this calculation.

## Fuel measurement and fallback policy
- The EGP 1.50/km blended fuel value is the current user-authorized planning override for this vehicle. Use it as a combined cost-per-kilometre input; do not enter it in a litres/100 km or CNG m3/100 km field.
- CNG consumption in m3/100 km and petrol consumption in L/100 km remain UNKNOWN until measured separately on this exact engine conversion.
- CNG pump price was reported at EGP 15.50/m3 on 2026-12-24. This is a dated market input and must be refreshed before any future fuel-component analysis. Petrol price must also be refreshed at refuelling.
- When measured CNG and petrol data become available, calculate their costs independently and compare the resulting blended EGP/km against the EGP 1.50/km planning override. Do not silently replace the user-approved value; require an explicit profile update.
- Never convert cubic metres to litres or mix units.
- Do not use factory Arrizo 5 1.5L figures or generic Lancer 1.8L figures as substitutes for measured consumption on this converted dual-fuel vehicle.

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
- The app does not assume the shift lasts 10 hours or the full day lasts 24 hours. The driver must enter the actual coverage minutes. Missing coverage produces NEEDS_DATA for rental-adjusted advice.
- The rental-period ledger stores timed, non-overlapping intervals. Manual entries now require start/end offsets from rental-period start; GPS foreground-service phase changes automatically append pickup, passenger, empty-return, reposition, and search/wait intervals with deterministic IDs, so retries are idempotent. The driver still records idle/unused periods manually to complete the coverage. Timed intervals cannot overlap, cannot exceed the paid coverage, and duration must match start/end. Legacy duration-only entries are preserved, but cannot be mixed with timed entries in one period until corrected/re-entered. Period close still requires exact minute and EGP reconciliation to one selected rental amount.
- The EGP 2.26/km maintenance reserve remains a proposed profile input; this PR does not establish it as a measured cost.
- DEC-03 now records the driver-approved personal vehicle inputs only. Global profitability thresholds, platform fare rules, commission assumptions and universal financial policies remain BLOCKED pending separate Human Director approval.
- PR Draft, Android CI and device validation must pass before these values are described as live in a released app.

## Updated ride and shift decision policy (PROPOSED, implemented on this unmerged branch)
The previous fixed floors of EGP 140 net/hour and EGP 6.50 net/km are superseded for this profile. They were not calibrated against the now-confirmed alternative rental modes (EGP 500/shift or EGP 800/full day) and would distort decisions if treated as final thresholds.

1. Compute the full operating cycle: pickup approach + passenger trip + expected empty return, with cycle duration and all required inputs.
2. Compute driver payout using the selected fare basis. If the shown fare is already driver payout after platform fees, do not deduct platform commission again. If it is before fees, deduct the applicable fee once.
3. Subtract EGP 1.50 × full-cycle kilometres for blended fuel and EGP 2.26 × full-cycle kilometres for the provisional maintenance reserve.
4. Choose one rental mode for the period: EGP 500 per shift OR EGP 800 for a full day. Never add the full-day charge to per-shift charges. Allocate once across all active and idle/search time within the selected period. EGP 50/hour is valid only when the EGP 500 charge covers the stated 10-hour reference shift; the full-day covered duration remains UNKNOWN. If the rental mode or its covered duration is missing, return NEEDS_DATA. Reconcile all ride allocations plus idle/search time to exactly one selected rental charge.
5. ACCEPT only when the ride's estimated contribution after its variable costs and allocated rental is positive. Do not apply the EGP 2,000 shift target as a net-payout pace rule until its gross/payout basis is confirmed.
6. WAIT when the contribution is positive but the offer does not support the remaining target pace or a better current-zone opportunity is plausible.
7. SKIP when the fully costed contribution is zero or negative.
8. NEEDS_DATA when fare basis, pickup distance, trip distance, expected empty return, or cycle duration is missing or stale. Never replace an unknown value with zero.
9. Include waiting/search time in shift-level reporting. Once the driver confirms the EGP 2,000 target basis, compare the corresponding accumulated amount against the remaining target and remaining shift time. Until then, display the target as unclassified gross income only; do not drive ACCEPT/WAIT/SKIP from it.
10. Never auto-accept, auto-reject, or cancel a ride; the result is advisory and the driver remains the decision-maker.

The EGP 1.50/km blended fuel input, EGP 500/shift rental, and EGP 800/full-day rental are driver-approved planning inputs. The EGP 2.26/km maintenance reserve is still only PROPOSED. The EGP 2,000 shift target basis is UNKNOWN and is not an acceptance threshold. Review operating costs against completed, cost-complete rides before describing maintenance or profitability thresholds as calibrated.

## Required calibration procedure
1. Record the installed engine code stamped on the engine block or in valid service/registration documents; record donor model/year if known.
2. Record the transmission, ECU, CNG conversion-kit type, and whether the system starts on petrol before switching to CNG.
3. For a representative operating window, record the odometer and refill CNG to automatic shutoff; capture the exact m3 dispensed.
4. Record petrol consumed/refilled independently over the same window; do not infer petrol use from the dashboard gauge alone.
5. Repeat over at least three representative windows, including typical Cairo traffic and air-conditioning use.
6. Save observation date, distance, m3, litres, prices, route mix, and fuel mode.
7. Calculate measured blended fuel cost per kilometre and compare with the current EGP 1.50/km planning value.
8. Keep the rental amount and its billing-period metadata separate from fuel and per-kilometre maintenance costs.

## Remaining implementation and verification gaps
- Confirm the V9 encrypted-store format with Android unit tests against legacy V1–V8 fixtures, V7 profile/decision data, V8 rental periods, and V9 time intervals; confirm GPS telemetry V7 reads V2–V6 and round-trips phase timing.
- Run the Android build and all Kotlin unit tests on the final PR head SHA; fix any failures before review.
- Verify the settings, rental-mode selection, profile persistence, offer calculator, live offer advice and in-motion cost output on a physical Android device.
- The V9 period ledger reconciles timed pickup/ride/return/reposition/search/wait/idle intervals to exactly one selected charge. Foreground-service phase transitions now automatically record GPS-bounded activity intervals; idle periods and GPS-gap intervals remain manual reconciliation items. Test service interruption, re-selection after a GPS gap, manual overlap rejection, and period close on an emulator and physical phone.
- The actual covered minutes for the driver's selected shift/day remain an input to be completed in the vehicle profile. No 10-hour or 24-hour duration is assumed.
- The final PR head must pass unit tests, Android emulator instrumentation, APK build and verification. Physical-device acceptance and independent review remain open. GPS gaps fail closed: the phase interval is not automatically billed when its gap baseline changes; the driver must reconcile the uncertain interval manually.


## Conflict control and source of truth
- This driver-specific profile is the controlling specification for this exact vehicle: Arrizo 5 (2023), driver-reported replacement Mitsubishi Lancer 1.8L engine, dual CNG + petrol, blended fuel cost EGP 1.50/km, and alternative rental modes of EGP 500/shift or EGP 800/full day.
- PR #182 contains an older, conflicting profile based on a proposed CNG consumption of 8.0 m³/100 km, a derived CNG-only fuel cost, and different per-kilometre/per-minute acceptance floors. Those figures are not approved inputs for this converted dual-fuel vehicle and must not be combined with this profile or treated as active.
- Keep PR #182 and PR #183 unmerged until their overlapping documentation is reconciled by the Human Director. This document does not authorize merging either PR.
- The EGP 2.26/km maintenance/wear reserve remains PROPOSED. The EGP 2,000 shift target is provisionally interpreted as driver payout after platform fees; the fare basis must still be confirmed in the offer/shift record.
- Runtime implementation has been added to this unmerged PR branch and remains NOT VALIDATED on a physical phone. The current implementation includes V8 ledger persistence and emulator smoke tests, but this does not mean it is present on main or in a released APK.
