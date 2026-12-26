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


## Explicit platform-fee integration

The canonical input now accepts exactly one of:
- platformFeePercent: percentage fee for a gross-before-fee fare; or
- platformFeeAmountEgp: a fee amount already assessed by a trusted schedule and expressed in EGP.

Supplying both is INVALID_INPUT. A gross fare with neither is NEEDS_DATA. A post-fee driver payout is not charged again; an explicit fee amount on that basis is INVALID_INPUT. The assessment exposes total platformFeeEgp plus percentage and fixed/assessed components separately.

PlatformCommissionEconomicsAdapter bridges PlatformCommissionSchedule into the kernel:
- Uber requires an explicit settlement scope and 1-based completed-ride ordinal; the EGP 100 charge applies only at ordinals divisible by ten in the supplied settlement cycle.
- DiDi requires an explicit observed fixed fee and evidence reference; the schedule applies 8% plus that fixed amount.
- Careem, inDrive and other platforms remain unsupported and return NEEDS_INPUT.
- The caller supplies the completion timestamp; no system clock or provider API is read.
- The DiDi helper currently rounds the 8% component half-up to the nearest piastre. This is inherited from the schedule implementation and remains PROPOSED until the Human Director confirms the currency-rounding rule.

The offer adapter and shift adapter can now accept an explicit fee amount; in-motion passes the explicit amount through its existing shift adapter. The schedule adapter still requires its own complete evidence inputs. No platform fee is inferred from an app name alone.

## Acceptance and evidence boundary

A commission schedule result is not a fare quote, a settlement statement, or proof that a platform applies the rule to a particular driver account or vehicle. Uber settlement scope must be selected explicitly. DiDi fixed fee must be observed and accompanied by an evidence reference. Missing evidence blocks net-profit advice.

All thresholds, fuel price/consumption, maintenance rate, empty-return distance, shift targets and daily rent remain separate inputs; this integration does not promote proposed values into verified policy.
