# Decision Memory Persistence — format v3

## Scope
Persist structured decision snapshots locally in the existing encrypted Driver Operations store. This phase persists snapshots and captures the first complete, actionable estimate shown by the live shift panel.

## Data and behavior
- `DriverOperationsState.decisionSnapshots` stores at most 500 immutable snapshots.
- Snapshot records preserve offer ID, provider, capture timestamp, recommendation, estimate metrics, structured input values, and provenance.
- Snapshot append is idempotent by offer ID: the first actionable decision is preserved and duplicate delivery cannot overwrite it.
- The live panel requests a snapshot only for ACCEPT, WAIT, or SKIP recommendations with a calculated net value; NEEDS_DATA and INVALID_INPUT states are not persisted as actionable decisions.
- Snapshot construction reuses the same coordinator input builder and deterministic engine used for the displayed recommendation.
- State validation rejects duplicate offer IDs, invalid snapshots, and oversized collections.
- The encrypted binary payload advances from format v2 to v3. Existing v1/v2 payloads remain readable and load with an empty snapshot collection; the next write upgrades them to v3.
- Snapshot provenance keys are serialized in sorted order for deterministic encoding.

## Privacy and safety
- AES-GCM encryption and the existing Android Keystore key remain in use.
- No network, cloud sync, raw notification text, trip addresses, coordinates, LLM content, ride action, or automatic calibration is introduced.
- Clearing Driver Operations data continues to delete the encrypted file and its key.

## Verification
CI is the source of truth for compilation, unit tests, and debug APK assembly. Physical-device migration and encrypted-file round-trip verification remain required.
