# Unified Ride Economics Engine

## Purpose

Provide one deterministic, offline calculation kernel for ride-offer, shift, and in-motion recommendations. Decision adapters may apply different profitability policies, but they must not recalculate fare, platform fees, fuel, wear, or operating distance.

## Required inputs

Every evaluation requires:
- Fare and fare basis: gross-before-platform-fee or driver-payout-after-platform-fee.
- Pickup approach distance (empty).
- Passenger trip distance.
- Empty return distance after drop-off.
- Full operating-cycle duration: pickup approach + passenger trip + expected empty return.
- Exactly one fuel-cost representation: either legacy liquid consumption (L/100 km) + price (EGP/L), or direct blended fuel cost (EGP/operating km). The blended input is used for vehicles with multiple fuel types; it does not invent litres or m³.
- Allocated rental share for the same operating-cycle duration. A missing allocation is unknown and returns NEEDS_DATA; an explicitly unconfigured rental may be represented as a confirmed zero.
- Maintenance / wear cost per operating kilometre.
- Other trip costs.

The three distance legs are independent. A missing leg is unknown and returns NEEDS_DATA. Explicit zero is valid for pickup or empty return only when the source confirms that no distance is required. The passenger trip must be positive. Pickup, passenger and return durations are also separate in the shift/in-motion path; missing pickup or return time cannot be replaced with zero.

## Canonical calculation

For gross fare:
`driverPayout = fare - (fare × platformFeePercent / 100)`

For a fare already shown as driver payout:
`driverPayout = fare`
and the platform fee is zero; it is never deducted again.

`totalOperatingKm = pickupKm + passengerTripKm + emptyReturnKm`

If a blended fuel rate is configured:

`fuelCost = totalOperatingKm × blendedFuelCostEgpPerKm`

Otherwise, use the legacy liquid-fuel pair:

`fuelCost = totalOperatingKm × fuelConsumptionLitersPer100Km / 100 × fuelPricePerLiter`

`rentalCost = allocatedRentalCostEgp`

`maintenanceCost = totalOperatingKm × maintenanceCostPerKm`

`operatingCosts = fuelCost + rentalCost + maintenanceCost + otherCosts`

The blended-fuel path never synthesizes liquid-fuel quantities. The rental allocation is the selected shift/full-day amount multiplied by the operating-cycle minutes divided by the explicitly configured coverage minutes. Missing mode, coverage or cycle duration returns NEEDS_DATA; it does not assume a 10-hour shift or 24-hour day.

`net = driverPayout - operatingCosts`

`netPerHour = net / (durationMinutes / 60)`

`netPerKm = net / totalOperatingKm`

The kernel separately exposes the platform fee and total deductions. It rejects missing inputs, out-of-range values, and non-finite derived results.

## Captain shift policy and platform commission — source-bounded

**Source:** Human Director's in-app message dated **14 Dec 2026, 23:19**. These are personal operating inputs, not universal driver defaults.

| Input | Value | Status |
|---|---:|---|
| Net shift target | EGP 1,000 | VERIFIED |
| Rental | EGP 500 / shift | VERIFIED |
| Fuel allowance | EGP 250 / shift | VERIFIED; whether it covers both CNG and petrol is UNKNOWN |
| Shift duration | 480 minutes / 8 hours | VERIFIED |
| Maximum shift distance | 200 km | VERIFIED |
| Minimum offer net floor | EGP 10 / operating km | VERIFIED |

Derived arithmetic (not separate driver statements): EGP 1,750 before platform commission = 1,000 + 500 + 250; EGP 218.75/hour = 1,750 ÷ 8; EGP 8.75/km = 1,750 ÷ 200. These planning ratios exclude platform commission and unmeasured costs and must not be represented as net offer floors. The confirmed EGP 10/km floor is a separate net-per-operating-kilometre rule.

Platform charges:
- Uber: EGP 100 for each 10 completed rides (**VERIFIED**); EGP 10 per completed ride is only a straight-line allocation (**DERIVED**). The settlement scope (account or vehicle) is UNKNOWN.
- DiDi: 8% plus a variable EGP 8–16 charge (**VERIFIED**). The conditions/time windows choosing the fixed amount are PROPOSED / UNKNOWN; do not infer a schedule.
- Careem, inDrive and any other platform have no approved rule in this policy; never apply a generic percentage.

Unconfirmed vehicle inputs:
- EGP 800/full-day rental: **PROPOSED**, not an approved or driver-confirmed rate.
- EGP 1.50/blended fuel EGP/km: **PROPOSED**, not measured or approved.
- EGP 2.26/km wear reserve and any prior per-hour/soft-floor thresholds: **PROPOSED**.
- The EGP 250 shift fuel allowance is the currently confirmed fuel budget; whether it includes CNG as well as petrol remains UNKNOWN.

Missing or stale source values stay UNKNOWN and produce NEEDS_DATA. The LLM must not calculate or invent financial values. These inputs are policy facts and the deterministic kernel is the only calculation authority.

## Adapters

- `RideOfferEconomicsEngine` applies the offer calculator's configured net/hour and net/km floors over the canonical kernel.
- `ShiftDecisionEngine` additionally requires source provenance for every used value, then applies shift profitability thresholds.
- `InMotionDecisionEngine` includes all three distance legs and all three time legs in candidate economics, passes the same blended-fuel/rental inputs to the canonical kernel, and includes rent in unpaid pickup and reposition cost.
- `RideOfferEconomicsPanel` asks for separate pickup, trip and empty-return distances, a full-cycle duration, and displays the combined operating distance.
- `ShiftDecisionCoordinator` requires sourced pickup, ride and return duration and passes their sum to the canonical kernel.
- `VehicleRentalAllocationEngine` owns the mutually exclusive PER_SHIFT / FULL_DAY rental-rate and allocation rules shared by the offer, shift and movement surfaces.

No adapter is allowed to replace an unknown empty return with zero.

## Safety and limits

- The kernel has no network, LLM, location, or provider-app dependency.
- It outputs an estimate and recommendation only; it does not accept, reject, cancel, or navigate a ride.
- The driver must confirm the fare basis, fee, route distances, duration, and other costs.
- The shift screen retains source/provenance reporting for blended fuel and allocated rental.
- The rental period is reconciled by a timed activity ledger. GPS phase transitions append pickup, passenger, empty-return, reposition and search/wait intervals; manual idle time fills the remaining covered minutes. The rules reject timed overlap, duration/window mismatch, mixed legacy-duration/timed entries, over-allocation, and close until every covered minute and the single selected rent charge reconcile.
- In-motion screen interaction remains voice-only unless stationary speed data is fresh. A stale zero-speed value is not treated as proof of a stopped vehicle.
- Real road/device validation remains separate from unit tests and CI.
