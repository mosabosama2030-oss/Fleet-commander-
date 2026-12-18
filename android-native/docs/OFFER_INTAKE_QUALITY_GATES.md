# Ride-offer intake quality gates — batch 02

This batch hardens the two explicitly enabled intake sources without expanding permissions or adding external services.

## Stage 1 — Cross-source semantic duplicate guard
- Compare structured offer fields from the encrypted inbox before publishing a new observation.
- Only collapse an event when provider, fare/currency, distance meaning/value, pickup, and destination match.
- Use an 8-second observation window; partial offers and unknown distance semantics are retained.
- Route values are normalized only in memory for comparison; no notification or screen body is stored.

## Stage 2 — Accessibility event rate control
- Window transitions remain immediate.
- Noisy window-content events are sampled at most once per 400 ms.
- Clock reversal resets the sampling window; invalid elapsed times are rejected.

## Stage 3 — Accessibility node lifecycle
- Recycle child AccessibilityNodeInfo objects after reading.
- Recycle queued nodes if bounded traversal exits early, and recycle the active root.
- Keep the existing 220-node / 1,200-character cap and password-node exclusion.

## Stage 4 — Persistence-before-publish integration
- A duplicate does not create another inbox row or live event-bus publication.
- New observations retain the encrypted, structured-fields-only persistence path.

## Stage 5 — Deterministic regression tests
- Verify cross-source duplicate recognition, provider/route mismatch, time-window boundaries, partial-event retention, and accessibility throttling.
- CI tests are not a substitute for device acceptance. Physical Uber/DiDi screen compatibility remains NOT_RUN until tested on the target handset.

## Safety boundaries
No automatic accept/reject, taps, gestures, screenshots, broad app monitoring, new Android permissions, paid APIs, Neon, or deployment.
