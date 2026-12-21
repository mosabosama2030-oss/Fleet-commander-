# Local H3 Zone Grid

## Five implementation stages

1. Cell geometry: derive the current cell's bounded neighborhood using H3 gridDisk, cellToBoundary, and cellToLatLng.
2. Evidence binding: join completed driver-entered operating windows only when their zone key has the H3 cell-address format.
3. Local visual layer: draw H3 polygons in Android Compose without a paid map SDK, remote tiles, or remote location service.
4. Driving integration: use only the last confirmed GPS cell and selected H3 resolution in the Driving screen.
5. Regression checks: cover medians, negative outcomes, named-zone exclusion, cell isolation, and real zero-value observations.

## Evidence semantics

- The current location is a coarse H3 cell from on-device GPS telemetry. This feature does not store or transmit raw coordinates.
- Historical colors come only from driver-entered completed operating windows whose zone key matches the H3 cell-address format.
- Positive, negative, and zero realized net rates remain distinct.
- A cell without a matching completed sample remains neutral and carries no assumed earnings or demand.

## Explicit limits

This is a local H3 cell grid, not a road map. It has no street names, road geometry, traffic, Cairo Ring Road polygon, or live Uber/DiDi demand feed. The maximum neighborhood contains 19 cells around the last confirmed GPS cell and remains unavailable until a usable cell exists. Colors describe the driver's own recorded operating windows only; they do not estimate market-wide demand.

The Android module already depends on com.uber:h3-android:4.5.1. This feature reuses that dependency and does not add a paid service.
