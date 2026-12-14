# Unified Ride Economics Engine

## Purpose

Provide one deterministic, offline calculation kernel for ride-offer, shift, and in-motion recommendations. Decision adapters may apply different profitability policies, but they must not recalculate fare, platform fees, fuel, wear, or operating distance.

## Required inputs

Every evaluation requires:
- Fare and fare basis: gross-before-platform-fee or driver-payout-after-platform-fee.
- Pickup approach distance (empty).
- Passenger trip distance.
- Empty return distance after drop-off.
- Door-to-door duration from accepting the offer to drop-off.
- Vehicle fuel consumption and fuel price.
- Maintenance / wear cost per operating kilometre.
- Other trip costs.

The three distance legs are independent. A missing leg is unknown and returns NEEDS_DATA. Explicit zero is valid for pickup or empty return only when the source confirms that no distance is required. The passenger trip must be positive.

## Canonical calculation

For gross fare:
`driverPayout = fare - (fare × platformFeePercent / 100)`

For a fare already shown as driver payout:
`driverPayout = fare`
and the platform fee is zero; it is never deducted again.

`totalOperatingKm = pickupKm + passengerTripKm + emptyReturnKm`

`fuelCost = totalOperatingKm × fuelConsumptionLitersPer100Km / 100 × fuelPricePerLiter`

`maintenanceCost = totalOperatingKm × maintenanceCostPerKm`

`operatingCosts = fuelCost + maintenanceCost + otherCosts`

`net = driverPayout - operatingCosts`

`netPerHour = net / (durationMinutes / 60)`

`netPerKm = net / totalOperatingKm`

The kernel separately exposes the platform fee and total deductions. It rejects missing inputs, out-of-range values, and non-finite derived results.

## Adapters

- `RideOfferEconomicsEngine` applies the offer calculator's configured net/hour and net/km floors over the canonical kernel.
- `ShiftDecisionEngine` additionally requires source provenance for every used value, then applies shift profitability thresholds.
- `InMotionDecisionEngine` includes all three distance legs in the remaining shift kilometre budget and calls the offer adapter, which now calls the same kernel.
- `RideOfferEconomicsPanel` asks for the empty-return distance and displays the combined operating distance.

No adapter is allowed to replace an unknown empty return with zero.

## Safety and limits

- The kernel has no network, LLM, location, or provider-app dependency.
- It outputs an estimate and recommendation only; it does not accept, reject, cancel, or navigate a ride.
- The driver must confirm the fare basis, fee, route distances, duration, and other costs.
- The shift screen retains source/provenance reporting.
- In-motion screen interaction remains voice-only unless stationary speed data is fresh. A stale zero-speed value is not treated as proof of a stopped vehicle.
- Real road/device validation remains separate from unit tests and CI.
