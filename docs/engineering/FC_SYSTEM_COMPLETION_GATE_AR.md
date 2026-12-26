# Fleet Commander — System Completion Gate (FC-SYSTEM-COMPLETE-01)

- **Status:** PROPOSED execution contract; this file does not approve financial, privacy, hosting, or product decisions.
- **Repository baseline:** `main` at `448b37662e6a2c97848e1416df55d52d7f17ba99` when this Issue was opened.
- **Human authority:** MOSAAB — Human Director.
- **Rule:** no item becomes DONE from code existence alone; DONE requires exact-head CI, dependency integration, acceptance evidence, and human approval where required.

## 1. Verified work already in flight

The following are existing open PRs and must be completed/reviewed rather than duplicated:
- #189 → #190 → #191 → #193 → #194: read-only backend captain assistant stack.
- #195 → #198: Android commission schedule and integration into unified ride economics.
- #162 → #168 → #170: offer intake, retry and consent-generation gate.
- #173: GPS service-start boundary (stale base; compare/rebase required before integration).
- #175 → #185: captain intelligence/evidence synthesis followed by design-system work.
- #183 → #186: vehicle/rental/GPS phase and Android premium shell.
- #192: proposed offer-floor, destination-value and fatigue protocols; thresholds remain PROPOSED.
- #196: shift start/close checklists and encrypted local cash/odometer close ledger.
- #199: assistant model adoption, provider status, chat scroll and voice preferences.
- #188: Android CI branch filter update.

PR states, head SHAs, checks, and dependency edges must be re-read immediately before each integration. None of these PRs is accepted merely because its CI passed.

## 2. Blocking human decisions (must remain UNKNOWN until written approval)

1. DEC-03: canonical worked examples and net-profit accounting for a complete shift, including commission treatment and settlement basis.
2. DEC-05: approved operating-cost categories and attribution (fuel, maintenance, rent, tolls, parking, repairs, gas/petrol mix, etc.).
3. DEC-09: currency precision, rounding and display rules; use integer piastres at storage/API boundaries until approved.
4. DEC-10: location consent, sampling interval, retention/deletion, background service behavior and allowed uses.
5. DEC-11: routing/map provider, data rights, quota, zero-cost condition and fallback.
6. AI hosting: prove in-country processing and 100% free availability; until then remote LLM stays disabled by default.
7. Vehicle economics: exact installed Lancer 1.8 engine identity, measured CNG/petrol consumption, gearbox/ECU compatibility, and odometer-derived operation records.
8. Uber settlement scope and DiDi fixed-fee/time-band mapping; never infer from platform name alone.
9. Product acceptance on a physical target Android handset and safe driving use.

## 3. Required shared contracts

### 3.1 EvidenceEnvelope
Every fact must include: `value | status(EXTRACTED/DERIVED/PROPOSED/UNKNOWN) | sourceRef | observedAt | validUntil | schemaVersion`.
- UNKNOWN has null value.
- EXTRACTED requires a concrete permitted input.
- DERIVED must cite exact inputs and algorithm version.
- PROPOSED is never silently promoted to an active policy.

### 3.2 Offer identity and lifecycle
`OfferKey = platform + accountScope? + providerEventId? + normalizedFingerprint + receivedAtBucket`.
Lifecycle: RECEIVED → VALIDATED → PARSED/PARTIAL/UNPARSEABLE → EVALUATED/ABSTAINED → ACCEPTED_BY_DRIVER/DECLINED_BY_DRIVER/EXPIRED/SUPERSEDED.
- Idempotency key and consent-generation token required for every async persistence.
- Revoke consent increments generation; any queued write from an older generation is rejected.
- Stale, duplicate, partial, or malformed notifications must never be presented as a fresh actionable offer.

### 3.3 Economics boundary
One canonical kernel for offer, shift and in-motion calculations.
- All distance legs explicit: approach-to-pickup + passenger trip + empty return.
- Fare basis explicit: gross-before-fee OR driver-payout-after-fee.
- Commission must be exactly one of a verified percentage or explicit observed amount.
- Vehicle/fuel/rent/maintenance/other costs require source and time basis.
- Missing critical data returns NEEDS_DATA; invalid ranges return INVALID_INPUT; no default zero for unknown values.
- Net/hour and net/km must use the same assessed operating minutes and distance set, with no double deduction.
- Financial records use integer minor units at boundaries; conversion/rounding waits for DEC-09.

### 3.4 Captain decision envelope
Output must carry: decision, reason codes, evidence refs, missing fields, freshness, confidence only if calibrated, generatedAt, engine version, and required human action.
Only allowed recommendations: ACCEPT / SKIP / WAIT / HOLD_POSITION / CONTINUE_TO_PICKUP / CONTINUE_PASSENGER_TRIP / NEEDS_DATA / ABSTAIN. The assistant never clicks, accepts, rejects, navigates or sends financial actions.

### 3.5 Shift protocol
Start checklist: safety/vehicle state, odometer, active shift identity, consent state.
Live shift: aggregate sourced trips, costs and driver-entered data; no fabricated totals.
Close: reconcile opening cash + cash received − cash expenses against counted cash; reconcile odometer distance; surface discrepancies; link each amount to a source; persist locally and encrypted.
A checklist result is not a safety certification. A cash/odometer difference is a discrepancy, not an inferred cause.

### 3.6 Offline-first data
Canonical operational source remains local on device, consistent with human decision 11. No automatic cloud synchronization. Manual export/import requires schema version, checksum, explicit user action, conflict report, import preview and rollback.
AI may be remote only after the in-country/free decision is proven and approved; redact local operational data by default.

## 4. Required modules and acceptance gates

| Module | Required implementation | Acceptance evidence |
|---|---|---|
| A. Offer intake | Notification/Accessibility adapters; bounded traversal; consent gate; parsers; idempotency; retry; stale detection | Authorized de-identified fixtures, permission/revocation tests, OEM/device matrix |
| B. Economics | One money/distance/cost kernel; platform fee adapters; vehicle profile; fuel ledger | Golden trip + full-shift cases approved under DEC-03/05/09; cross-engine parity |
| C. Decision intelligence | Offer floor; destination follow-on value; shift target forecast; fatigue prompts; zone rank; evidence fusion/stability | Offline replay, baseline comparison, calibration, low-sample abstention |
| D. Shift operations | Start/resume/pause/close; odometer; cash reconciliation; expenses; encrypted local history | Persistence/reopen, crash recovery, corruption, migration, export/import tests |
| E. GPS and zones | Consent-aware foreground service; sampling policy; H3; route adapter; map matching only if approved | Revocation/device/OEM tests, route rights and provider decision, background battery tests |
| F. Captain assistant | Local deterministic tools; safe read-only tool contracts; LLM gateway; citation and numeric guards; voice | Prompt injection, fabricated number, timeout, offline, provider-free tier, Arabic voice device matrix |
| G. Web/PWA | Independent Web UI with shared domain contracts; import/export, responsive RTL | Browser matrix, parity contract tests, offline state truthfulness |
| H. Security/privacy | Android Keystore, encrypted repositories, permission purpose, data minimization, delete/export, audit | Threat model, dependency scan, static checks, backup/restore and key invalidation |
| I. Release | Build flavors, signed release process, artifact provenance, rollback, crash/ANR, battery | Reproducible release APK, manifest audit, physical device acceptance, release checklist |

## 5. Non-negotiable safety invariants
- No automatic platform click/accept/reject, gesture, cancellation, message or financial transaction.
- While a passenger is aboard, passenger-trip continuity outranks every recommendation.
- While approaching pickup, pickup continuity outranks offers and zone ranking.
- Driving interaction is brief voice-first; any task requiring touch/reading is deferred until stopped safely.
- No live demand claim from notification counts alone.
- No sensitive raw screen text, audio or precise location leaves device without explicit approved purpose.
- No external LLM receives fare, route, trip, GPS, profile, or account secrets by default.
- No remote sync after the local-only storage decision unless MOSAAB explicitly supersedes it.

## 6. Test pyramid

1. Pure unit/property tests: money boundaries, distance legs, rounding, lifecycle, dedupe, clock skew, consent generation, stability gate, overflow.
2. Golden contract tests: same inputs to offer/shift/in-motion must yield identical net and fee breakdown.
3. Persistence tests: encrypted local store, atomic writes, key loss, corruption, migration, retention/deletion.
4. Android instrumentation: notification permission, Accessibility service, process death, foreground GPS, audio routing, UI RTL, emulator and physical OEM devices.
5. Web integration: import/export round-trip, offline state, RTL and domain parity.
6. Security: secret redaction, auth, rate limits, request bounds, SSRF surface, prompt injection, data leakage, dependency audit.
7. Field validation: opt-in driver trial with synthetic or user-authorized data; no automatic actions.

CI PASS is necessary but not sufficient. The exact PR head must have its own green required workflow and uploaded artifact; tests skipped are explicitly NOT RUN.

## 7. Definition of DONE
A feature is DONE only when:
- Its Issue has one owner and a recorded CLAIM/base SHA/changed paths.
- Implementation and tests are in one reviewable PR.
- The PR has no overlapping unreviewed file ownership and its dependency parents are resolved.
- Exact-head CI is green; changed workflows and all affected test targets ran.
- No TODO/FIXME placeholder remains in the accepted path.
- Domain parity, privacy, safety and failure behavior are covered.
- Device-level acceptance is complete where hardware is involved.
- Human Director approves any policy decision or release.
- Merge and deployment permissions remain exclusively with MOSAAB.

## 8. Execution order

1. Review and stabilize existing branches; fix PR descriptions/issue linkage and remove duplicate ownership.
2. Merge-ready review in dependency order only after Human Director's decision; rebase stale PRs safely.
3. Complete core economics and golden examples after DEC-03/05/09.
4. Complete offer intake + retry + consent integration and handset acceptance.
5. Connect shift start/close records to canonical trip/cost aggregation without duplicating state.
6. Complete GPS consent and route-provider decisions; validate battery/OEM behavior.
7. Complete assistant tool/data wiring; remote LLM stays disabled until free/in-country test.
8. Web/Android domain parity, export/import, security, then release APK acceptance.

This is a work contract, not proof that any listed module exists or is complete.