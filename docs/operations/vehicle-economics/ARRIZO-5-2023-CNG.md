# Vehicle Economics Profile — Chery Arrizo 5 (2023), Dual Fuel

**Status:** Approved operating-policy specification; runtime integration is not yet verified.  
**Profile owner:** Driver-configured vehicle profile.  
**Platforms:** Uber and DiDi.  
**Currency:** EGP. Distances: km. Time: minutes.

## 1. Confirmed vehicle identity

| Field | Value | Evidence status |
|---|---|---|
| Make / model | Chery Arrizo 5 | VERIFIED — driver confirmation |
| Model year | 2023 | VERIFIED — driver confirmation |
| Fuel system | Dual fuel: CNG + gasoline | VERIFIED — driver confirmation |
| Actual CNG consumption | Not measured | UNKNOWN |
| Actual gasoline consumption during start/transition/use | Not measured | UNKNOWN |
| Gearbox / trim | Not supplied | UNKNOWN |

Do not infer CNG consumption from the factory gasoline-consumption figure. Do not treat the manufacturer's gasoline figure as a CNG figure.

## 2. Fuel and vehicle-cost parameters

| Parameter | Initial value | Status / handling |
|---|---:|---|
| CNG retail price | 15.50 EGP/m³ | VERIFIED as reported effective 10 Dec 2026; refresh when price changes |
| CNG planning consumption | 8.0 m³/100 km | PROPOSED calibration placeholder only; not a measured vehicle fact |
| CNG planning cost | 1.24 EGP/km | DERIVED: 15.50 × 8.0 ÷ 100 |
| CNG sensitivity band | 7–9 m³/100 km | PROPOSED test band; implies 1.085–1.395 EGP/km at the stated price |
| Gasoline price | Not configured | UNKNOWN until octane/paid price is confirmed |
| Gasoline use per km / start | Not configured | UNKNOWN; measure separately |
| Maintenance + wear reserve | 1.50 EGP/km | PROPOSED planning allowance |
| Depreciation / risk reserve | 0.76 EGP/km | PROPOSED planning allowance |
| Combined non-fuel reserve | 2.26 EGP/km | DERIVED from the two proposed allowances |

**Temporary planning cost:** 3.50 EGP/km = 1.24 CNG + 2.26 maintenance/depreciation reserve. This is a lower-bound planning estimate because gasoline use is not yet included. The live engine must add measured gasoline-start/transition cost separately; it must never silently treat missing gasoline cost as zero.

### Canonical cost formula

`C_vehicle = (distance_km × CNG_m3_per_100km ÷ 100 × CNG_price) + (gasoline_litres × gasoline_price) + (distance_km × maintenance_wear_per_km) + other_vehicle_costs`

Where gasoline consumption is measured per shift/period, allocate its cost over the corresponding driven kilometres. Keep CNG and gasoline quantities and prices separate.

For a provisional 180 km shift, the planning placeholders imply:
- CNG: 223.20 EGP
- Maintenance/wear/depreciation reserve: 406.80 EGP
- Subtotal: 630.00 EGP
- Plus gasoline and any other actual costs, currently UNKNOWN.

## 3. Fare-basis and distance rules

1. Every offer must declare whether the displayed amount is gross before platform commission or the driver's payout after commission.
2. Deduct platform commission exactly once. If the amount is already driver payout, commission deduction is zero.
3. Include unpaid pickup distance/time, passenger-trip distance/time, and expected empty reposition/return distance/time.
4. Unknown distance or duration is UNKNOWN, not zero. A confirmed zero may be entered as zero. If empty-return exposure cannot be estimated from destination/zone evidence, return NEEDS_DATA or WAIT; do not fabricate certainty.
5. Calculate net after platform fees and all estimated operating costs. Keep the driver's payout, operating costs, and net as separate fields.
6. Do not accept overlapping Uber and DiDi offers.

## 4. Locked ride-decision thresholds

These are initial operating-policy thresholds, not claims about guaranteed market earnings. Apply them to **net after platform commission and estimated vehicle costs**, with pickup + passenger trip + expected empty-return legs included.

| Decision | Rule |
|---|---|
| ACCEPT | Net > 0 AND net/km ≥ 10.00 EGP AND net/min ≥ 3.50 EGP/min |
| WAIT / REASSESS | Net > 0, but ACCEPT is not met, and at least one soft floor is met: net/km ≥ 8.00 EGP OR net/min ≥ 2.50 EGP/min |
| SKIP | Net ≤ 0, OR both soft floors fail (net/km < 8.00 AND net/min < 2.50) |
| NEEDS_DATA | Fare basis, payout, required route/time, fuel-cost inputs, or required empty-return estimate is missing or invalid |

A strategically useful destination may upgrade SKIP to WAIT for reassessment only when the destination advantage is supported by current demand/zone evidence. It must never bypass the ACCEPT economic floors.

Pickup approach is part of total distance and time. A default pickup approach target of ≤3 km is a dispatch preference, not a substitute for the full economics calculation; longer pickups require the same complete thresholds to pass.

## 5. Shift target

The driver's 2,000 EGP target is tracked as **driver payout after platform commission and before vehicle operating costs**, unless the driver later changes this definition. It is a shift progress target, not a per-ride net-profit threshold and not a guarantee.

## 6. Calibration protocol

Replace proposed values with measured values after at least three representative full-to-full CNG observations:
1. Fill CNG to automatic shutoff; record meter quantity and odometer.
2. Drive normal work conditions; record distance.
3. Refill to automatic shutoff; record the quantity purchased.
4. Calculate CNG consumption = refill m³ ÷ distance km × 100.
5. Separately record gasoline litres and spend used for cold starts, switching, or fallback.
6. Record actual maintenance/wear costs over a rolling distance window; do not double-count depreciation.
7. Update the profile from observed values and retain timestamp/source for every parameter.

## 7. Runtime integration gate — do not claim active until complete

The repository's current canonical economics kernel at the time this specification was prepared accepts a single liquid-fuel field in **litres/100 km** and a single fuel price in **EGP/litre**. The current vehicle profile and shift decision models use the same liquid-fuel shape. They cannot correctly represent a dual-fuel CNG + gasoline vehicle using the above parameters.

Required implementation before this policy is active in the app:
- Introduce a typed fuel model supporting separate CNG m³/100 km and EGP/m³, plus gasoline litres/100 km (or shift-level litres) and EGP/litre.
- Persist the new profile safely with a versioned migration; preserve existing profiles and history.
- Route offer, shift, empty-search, and in-motion cost calculations through the same dual-fuel economics kernel.
- Keep unknown fuel quantities unknown; no implicit zero defaults.
- Add unit tests for CNG-only, dual-fuel start-up, gasoline fallback, fare-basis commission handling, all three distance legs, missing-data fail-closed behavior, and decision thresholds.
- Run Android unit tests and build checks; verify on a real device before declaring the configuration operational.

## 8. Evidence references

- Egypt CNG vehicle price reported as 15.50 EGP/m³ effective 10 Dec 2026: Ahram Online, 10 Dec 2026 (https://english.ahram.org.eg/newscontent/3/12/585556/business/economy/egypt-raises-fuel-prices-by-up-to--in-second-hike-.aspx).
- CNG operator information and station network: Cargas (https://www.cargas.com.eg/English/Default.aspx).
- Arrizo 5 2023 gasoline variant reference; not evidence of CNG consumption: Hatla2ee (https://eg.hatla2ee.com/en/new-car/chery/Arrizo-5/37476).
