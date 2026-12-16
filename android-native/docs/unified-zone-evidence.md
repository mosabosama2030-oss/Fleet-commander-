# Unified zone evidence and live guidance

## Two distinct evidence sources

The existing `ZonePerformanceIntelligenceEngine` now reads two separately typed sources:

1. **Completed rides:** one manually confirmed outcome per completed ride. Net/hour includes only the recorded pre-ride search wait plus the ride duration. Net/km uses the ride's recorded distance.
2. **Complete operating windows:** one driver-confirmed interval in one stable zone. The interval includes waiting, empty circulation, unpaid pickup, passenger driving and all actual costs.

A whole operating window may already contain a completed ride recorded in the journal. The two cohorts are therefore **never pooled** into a common sample count or common median; doing so could double-count earnings, time and kilometres.

## Live selection policy

- At least five valid operating windows must lie in the preceding six hours, and the newest window must have ended within the last fifteen minutes. When this cohort qualifies, it takes precedence.
- Otherwise, at least five completed rides must each have their own observation timestamp within the preceding fifteen minutes.
- If neither cohort qualifies, no live zone estimate is returned.
- The movement ranker continues to use the same source-aware estimate for the current zone and destination zones; it still requires fresh, driver-confirmed route distance/time and subtracts fuel, wear and time opportunity cost.
- Negative actual net remains valid evidence. No loss is clipped to zero.
- Duplicate, malformed, non-finite, overlapping, stale and future observations do not become live decision evidence. New overlapping windows are rejected on save; legacy/imported overlaps are excluded from analysis with the newest observation taking precedence.

## Manual capture

The Android live-driving panel stores complete operating windows in encrypted DriverOperationsStore V6. The driver enters:

- A stable coarse zone key (for example `nasr-city`, not an address or coordinates).
- Actual net after all costs for the entire window; a negative result is allowed.
- Total operating minutes and total operating kilometres for that same window.
- The number of minutes since the window ended.

The app stores the derived observation-end timestamp separately from the actual entry timestamp. This prevents late entry from making an old window appear new. Capture is available only during an active, non-paused shift and only when the driving screen-interaction gate permits screen use.

## Boundaries

This is personal, driver-entered operational evidence—not a live demand feed. It does not infer market-wide requests, scrape platforms, request routes, start navigation, or accept/reject rides. The existing `ZonePerformanceIntelligenceEngine` and `ZoneRepositionRankingEngine` remain the sole zone recommendation path.
