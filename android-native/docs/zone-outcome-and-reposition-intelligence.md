# Zone Outcome and Reposition Intelligence

## Status

- VERIFIED in parent source: ride outcomes and decision snapshots are stored locally in an encrypted Android Keystore-backed file.
- ADDED here: optional coarse origin-zone key and explicit pre-offer search-wait minutes; encrypted payload format v4 reads legacy v1-v3 with null values for these fields.
- ADDED here: retrospective zone aggregation, coarse grid key generation, and deterministic multi-candidate reposition ranking.
- NOT CLAIMED: live Cairo demand, H3, live route/ETA acquisition, automatic zone tagging, automatic navigation, or device-road validation.

## Evidence rules

A completed ride is eligible only when its origin zone, pre-offer wait, actual net, total operating kilometres, and duration are all known. Explicit zero wait is valid; a missing value is not zero. Skipped offers are not recorded as zero-revenue rides.

net/hour = sum(actual net) / sum(pre-offer wait + ride duration) * 60

net/km = sum(actual net) / sum(actual total operating kilometres)

The default learning window is 30 days. Sample maturity is descriptive only: exploratory (<5), limited (5-19), provisional (20+). It is not a statistical confidence interval.

## Spatial key

CoarseZoneCell creates grid01:v1:<lat-cell>:<lon-cell> from a GPS fix. This 0.01-degree rectangular grid is roughly 1.1 km north/south with east-west width varying by latitude. It is not H3. Only the coarse key should be persisted; raw coordinates are not stored. The journal currently asks the driver to enter a coarse area label. The GPS-to-journal handoff is not connected yet.

## Reposition ranking

The ranker requires fresh evidence for the current zone and each destination, a valid shift budget, vehicle costs, and supplied route distance/time.

current expected capacity = min(current net/hour × remaining hours, current net/km × remaining km)

destination capacity = min(destination net/hour × remaining hours after travel, destination net/km × remaining km after travel)

reposition cost = fuel + wear + value of driver time

advantage = destination capacity − reposition cost − current capacity

A target is recommendable only when its advantage meets both the absolute and percentage safety floors. The ranker returns a recommendation object; it does not invoke routing or navigation. Existing in-motion orchestration remains responsible for phase/GPS freshness and driver confirmation.