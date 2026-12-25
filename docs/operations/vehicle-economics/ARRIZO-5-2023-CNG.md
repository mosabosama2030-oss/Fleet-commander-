# Vehicle Economics Profile — Chery Arrizo 5 (2023), Dual Fuel

**Status:** Mixed-source vehicle profile. Captain-confirmed inputs are marked VERIFIED; unmeasured vehicle costs and unapproved alternatives remain PROPOSED or UNKNOWN. Runtime integration is not yet verified.  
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
| CNG retail price | 15.50 EGP/m³ | VERIFIED as a dated reported price effective 10 Dec 2026; refresh when price changes |
| Captain fuel allowance | 250 EGP / 8-hour shift | VERIFIED — captain-reported; whether it includes CNG and gasoline is UNKNOWN |
| Blended fuel override | 1.50 EGP / operating km | PROPOSED — not approved or measured; do not prefill or use as a verified cost |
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

## 4. Verified ride floor and proposal boundaries

The only driver-confirmed per-distance offer floor currently recorded is **10 EGP net per operating kilometre**, including pickup approach, passenger trip and expected empty return. Apply it only when fare basis, platform charge, route distances, cycle time and the required cost inputs have valid sources.

The following values from earlier drafts are **not driver-approved rules** and must not be presented as confirmed:
- 3.50 EGP net/minute, 8.00 EGP/km soft floor, and 2.50 EGP/minute soft floor: **PROPOSED**.
- Pickup approach preference of 3 km or less: **PROPOSED**.
- Zone/destination advantage overriding an otherwise weak offer: **PROPOSED** and requires current evidence.

No approved fallback threshold for WAIT has been established beyond preserving uncertainty. Missing or stale required inputs return NEEDS_DATA; an unknown value is never zero. The confirmed 10 EGP/km net floor is an offer-level rule and is distinct from the derived shift-planning figure of 8.75 EGP gross revenue/km below.

## 5. Captain's shift target and platform charges

The captain's confirmed shift inputs, as stated in the in-app conversation on **14 Dec 2026 at 23:19**, are:

| Input | Value | Status / interpretation |
|---|---:|---|
| Net shift target | 1,000 EGP | **VERIFIED** — net target for the shift |
| Rental | 500 EGP / shift | **VERIFIED** |
| Fuel allowance | 250 EGP / shift | **VERIFIED** — whether this includes CNG as well as gasoline is **UNKNOWN** |
| Shift duration | 8 hours / 480 minutes | **VERIFIED** |
| Maximum shift distance | 200 km | **VERIFIED** |
| Offer net floor | 10 EGP / operating km | **VERIFIED** |

Derived planning arithmetic (not separate direct statements):
- 1,750 EGP before platform commission = 1,000 net target + 500 rent + 250 fuel allowance.
- 218.75 EGP/hour = 1,750 ÷ 8 hours.
- 8.75 EGP/km = 1,750 ÷ 200 km.

The 1,750 EGP baseline excludes platform commissions and unmeasured costs such as maintenance/wear; therefore it is not a guaranteed gross-fare target. The 8.75 EGP/km shift-planning ratio is not the same metric as the confirmed 10 EGP/km net offer floor.

Platform charges:
- **Uber:** 100 EGP for every 10 completed rides (**VERIFIED**). A straight-line allocation is 10 EGP per completed ride (**DERIVED**); the account-versus-vehicle settlement scope remains **UNKNOWN**.
- **DiDi:** 8% plus a variable fixed charge between 8 and 16 EGP (**VERIFIED**). The exact time bands/conditions selecting 8 versus 16 EGP are **PROPOSED / UNKNOWN** until the captain confirms them.
- **Careem / inDrive / other:** no commission rule is approved here; do not apply a generic percentage or estimate.

Unapproved alternatives remain separate from the confirmed shift inputs:
- 800 EGP for a full day: **PROPOSED**, not a confirmed rental option.
- 1.50 EGP per operating kilometre as blended CNG + gasoline cost: **PROPOSED**, not a confirmed fuel rate.
- The previously used 2.26 EGP/km wear reserve remains **PROPOSED**; the component estimates are not measured vehicle costs.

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
