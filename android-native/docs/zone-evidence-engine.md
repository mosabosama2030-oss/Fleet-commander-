# FC Zone Evidence — Local operating-yield aggregation

## Purpose

Turn driver-confirmed operating windows into evidence for the in-motion zone comparison engine. A window belongs to one explicitly named operating zone and captures actual net, elapsed operating time and total operating distance.

## Evidence contract

- Include the complete window from entering/choosing the zone through its outcome: waiting, empty circulation, unpaid pickup approach and passenger driving.
- Use realized driver payout minus actual fuel, maintenance and other costs. Negative net is valid evidence; do not clamp losses to zero.
- Operating minutes include waiting and all driving legs. Operating kilometres include empty movement, pickup approach and paid driving.
- Each saved window is an independent sample. It must have a unique canonical UUID and a non-blank trimmed zone label.
- Current and alternative estimates require at least five windows in the prior six hours. Historical windows older than fifteen minutes may remain in the cohort, but its latest window must be no older than fifteen minutes; future-dated records and records outside the six-hour lookback are excluded.
- Rates are weighted from totals: sum(net) / sum(minutes) × 60 and sum(net) / sum(kilometres).
- The alternative is ranked using the lower of its remaining-time and remaining-distance earning capacities, not hourly yield alone.
- A reposition recommendation still requires the driver to provide a current route distance and time for the selected alternative. Missing route facts fail closed.

## Boundaries

This is a local, manual evidence layer. It does not infer a zone from raw GPS, use an undocumented platform feed, scrape ride-hailing apps, or guarantee future demand. No ride is accepted, rejected, cancelled, or navigated automatically. GPS coordinates remain outside this evidence model.
