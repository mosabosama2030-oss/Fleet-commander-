# Arrizo 5 (2023) with Mitsubishi Lancer 1.8L Engine — Dual-Fuel Operating Profile

Status: PROPOSED CONFIGURATION / NOT YET ACTIVE IN THE ANDROID RUNTIME

## Driver-confirmed vehicle facts
- Vehicle body/platform: Chery Arrizo 5.
- Model year: 2023.
- Installed replacement engine: Mitsubishi Lancer 1,800 cc (driver-reported).
- Current reported condition: running well (driver-reported; not an independent mechanical inspection).
- Fuel system: dual fuel (CNG + petrol).
- CNG consumption: UNKNOWN; measure on this exact vehicle.
- Petrol consumption and petrol share: UNKNOWN; measure on this exact vehicle.
- Exact engine code/family, donor model year, ECU, transmission compatibility, LPG/CNG kit specification, calibration, and changeover behavior: UNKNOWN.

## Powertrain facts and exclusions
- Do not model this vehicle as having the factory Arrizo 5 1.5L engine. The installed engine is driver-reported as a Mitsubishi Lancer 1.8L replacement.
- Do not use factory Arrizo 5 1.5L power, torque, or fuel-consumption figures as inputs to this vehicle's economics.
- "Mitsubishi Lancer 1.8L" is not a sufficiently precise engine identifier for selecting a fuel map or consumption figure. Capture the engine code and conversion-kit details before using donor-engine specifications.
- Public petrol-consumption figures for either the original Arrizo engine or a donor Lancer engine are not substitutes for measured consumption on this converted dual-fuel vehicle.
- CNG pump price was reported at EGP 15.50/m3 on 2026-12-24. This is a dated market input and must be refreshed before use.
- Petrol price must be confirmed at refuelling; do not assume a fixed price.

## Runtime configuration policy
Do not write fabricated CNG m3/100km or petrol L/100km values into the vehicle profile. The current Android economics kernel accepts one liquid-fuel pair (L/100km and EGP/L). It cannot faithfully represent dual-fuel operation as two independently priced fuels. Until the dual-fuel model is implemented, fuel economics must remain incomplete and the decision engine must return NEEDS_DATA rather than silently treating CNG as petrol or using Arrizo/Lancer factory averages.

## Required dual-fuel calculation
For an operating distance D km:
- cng_m3 = D * cng_m3_per_100km / 100
- petrol_liters = D * petrol_liters_per_100km / 100
- cng_cost = cng_m3 * cng_price_egp_per_m3
- petrol_cost = petrol_liters * petrol_price_egp_per_liter
- total_fuel_cost = cng_cost + petrol_cost
- fuel_cost_per_km = total_fuel_cost / D (when D > 0)

Store separate consumption, price, source, observation time, and confidence for each fuel. A measured blended EGP/km fallback is permitted only when its measurement window, distance, fuel quantities, and prices are recorded. Never convert cubic metres to litres or mix units.

## Initial planning policy (PROPOSED; not activated)
Shift objective: EGP 2,000 driver payout over a 10-hour shift. This assumes payout after platform fees; confirm before activation.
- Minimum estimated net contribution rate: EGP 140/hour.
- Minimum estimated net contribution per operating kilometre: EGP 6.50/km.
- Both floors must be met for ACCEPT only after complete, fresh fuel-cost inputs are available.
- Positive net but either floor missed: WAIT / compare with current zone opportunity.
- Net <= 0: SKIP.
- Missing/unknown fuel cost, fare basis, pickup distance, trip distance, empty-return distance, or duration: NEEDS_DATA; never replace unknown with zero.
- Include pickup approach + passenger trip + expected empty return.
- Never deduct platform commission twice. If fare is already driver payout after fees, platform fee is zero.
- Do not use a fixed minimum fare alone; derive the decision from full-cycle distance, duration, fuel, wear, and opportunity cost.

These floors are starting policy values, not verified optimal thresholds. Review after at least 30 completed, cost-complete rides across Uber and DiDi, segmented by time and zone. The engine swap makes recalibration mandatory; do not carry forward any previous vehicle-specific cost-per-km estimate as measured truth.

## Temporary maintenance reserve (PROPOSED)
The previously suggested EGP 2.26 per operating km is only a scenario placeholder. It is NOT validated for this replacement-engine setup. Replace it with a rolling reserve derived from actual service, engine, conversion-kit, tyres, brakes, suspension, battery, and repair records. Do not describe it as the car's actual maintenance cost.

## Required calibration procedure
1. Record the installed engine code stamped on the engine block or in valid service/registration documents; record donor model/year if known.
2. Record the transmission, ECU, and CNG conversion-kit type and whether the system starts on petrol before switching to CNG.
3. Fill CNG until automatic shutoff; record odometer and the quantity dispensed.
4. Record the petrol level/quantity independently; do not infer petrol use from the dashboard gauge alone.
5. Drive a representative operating window using normal dual-fuel behavior.
6. Refill CNG to automatic shutoff; record m3 and distance. Record petrol consumed/refilled over the same window, accounting for starts and changeovers.
7. Repeat over at least three representative windows, including typical Cairo traffic and air-conditioning use.
8. Save observation date, distance, m3, litres, prices, route mix, and fuel mode.
9. Keep CNG and petrol values separate; derive total EGP/km from measured costs.

## Implementation gap
This profile is not a live Android setting. The Android data model and UnifiedRideEconomicsEngine currently expose only fuelConsumptionLitersPer100Km and fuelPriceEgpPerLiter. A follow-up implementation must add a versioned dual-fuel profile, backwards-compatible encrypted-store migration, unified economics support, UI inputs, provenance/freshness, and tests before these values can affect live offer recommendations.
