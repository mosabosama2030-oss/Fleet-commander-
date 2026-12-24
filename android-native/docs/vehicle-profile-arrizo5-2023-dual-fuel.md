# Arrizo 5 (2023) Dual-Fuel Operating Profile

Status: PROPOSED CONFIGURATION / NOT YET ACTIVE IN THE ANDROID RUNTIME

## Verified driver-provided vehicle facts
- Vehicle: Chery Arrizo 5
- Model year: 2023
- Fuel system: dual fuel (CNG + petrol)
- CNG consumption: UNKNOWN; measure on this vehicle.
- Petrol consumption and petrol share: UNKNOWN; measure on this vehicle.
- Transmission/trim: UNKNOWN.

## Public reference facts
- Chery Egypt lists the Arrizo 5 1.5L engine at 114 HP and 141 Nm.
- Public petrol-consumption figures are not valid substitutes for this converted vehicle's measured dual-fuel consumption.
- CNG pump price was reported at EGP 15.50/m3 on 2026-12-24. This is a dated market input and must be refreshed before use.
- Petrol price must be confirmed at refuelling; do not assume a fixed price.

## Runtime configuration policy
Do not write fabricated CNG m3/100km or petrol L/100km values into the vehicle profile. The current Android economics kernel accepts one liquid-fuel pair (L/100km and EGP/L). It cannot faithfully represent dual-fuel operation as two independently priced fuels. Until the dual-fuel model is implemented, fuel economics must remain incomplete and the decision engine must return NEEDS_DATA rather than silently treating CNG as petrol.

## Required dual-fuel calculation
For an operating distance D km:
- cng_m3 = D * cng_m3_per_100km / 100
- petrol_liters = D * petrol_liters_per_100km / 100
- cng_cost = cng_m3 * cng_price_egp_per_m3
- petrol_cost = petrol_liters * petrol_price_egp_per_liter
- total_fuel_cost = cng_cost + petrol_cost
- fuel_cost_per_km = total_fuel_cost / D (when D > 0)

Store separate consumption, price, source, observation time, and confidence for each fuel. A measured blended EGP/km fallback is permitted only when its measurement window and distance are recorded. Never convert cubic metres to litres or mix units.

## Initial planning policy (PROPOSED; not activated)
Shift objective: EGP 2,000 driver payout over a 10-hour shift. This assumes payout after platform fees; confirm before activation.
- Minimum estimated net contribution rate: EGP 140/hour.
- Minimum estimated net contribution per operating kilometre: EGP 6.50/km.
- Both floors must be met for ACCEPT.
- Positive net but either floor missed: WAIT / compare with current zone opportunity.
- Net <= 0: SKIP.
- Missing/unknown fuel cost, fare basis, pickup distance, trip distance, empty-return distance, or duration: NEEDS_DATA; never replace unknown with zero.
- Include pickup approach + passenger trip + expected empty return.
- Never deduct platform commission twice. If fare is already driver payout after fees, platform fee is zero.
- Do not use a fixed minimum fare alone; derive the decision from full-cycle distance, duration, fuel, wear, and opportunity cost.

These floors are starting policy values, not verified optimal thresholds. Review after at least 30 completed, cost-complete rides across Uber and DiDi, segmented by time and zone.

## Temporary maintenance reserve (PROPOSED)
Use EGP 2.26 per operating km only for scenario analysis. It is not a verified cost for this car. Replace it with a rolling reserve derived from actual service, tyres, brakes, suspension, battery, and repair records.

## Required calibration procedure
1. Fill CNG until automatic shutoff; record odometer.
2. Drive a representative operating window using normal dual-fuel behavior.
3. Refill CNG to automatic shutoff; record m3 and distance.
4. Record petrol consumed/refilled separately over the same window, accounting for petrol-start or petrol-switch operation.
5. Repeat over at least three representative windows; do not infer consumption from the dashboard gauge alone.
6. Save observation date, distance, m3, litres, prices, route mix, and fuel mode.
7. Keep CNG and petrol values separate; derive total EGP/km from measured costs.

## Implementation gap
This profile is not a live Android setting. The Android data model and UnifiedRideEconomicsEngine currently expose only fuelConsumptionLitersPer100Km and fuelPriceEgpPerLiter. A follow-up implementation must add a versioned dual-fuel profile, backwards-compatible encrypted-store migration, unified economics support, UI inputs, provenance/freshness, and tests before these values can affect live offer recommendations.
