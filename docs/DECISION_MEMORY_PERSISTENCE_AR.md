# Decision Memory Persistence — format v3

## Scope
Persist structured decision snapshots locally in the existing encrypted Driver Operations store. This phase adds the storage contract only; it does not yet auto-capture snapshots from the live shift panel.

## Data and behavior
- `DriverOperationsState.decisionSnapshots` stores at most 500 immutable snapshots.
- Snapshot records preserve offer ID, provider, capture timestamp, recommendation, estimate metrics, structured input values, and provenance.
- Snapshot append is idempotent by offer ID: the first captured decision is preserved and duplicate delivery cannot overwrite it.
- State validation rejects duplicate offer IDs, invalid snapshots, and oversized collections.
- The encrypted binary payload advances from format v2 to v3. Existing v1/v2 payloads remain readable and load with an empty snapshot collection; the next write upgrades them to v3.
- Snapshot provenance keys are serialized in sorted order for deterministic encoding.

## Privacy and safety
- AES-GCM encryption and the existing Android Keystore key remain in use.
- No network, cloud sync, raw notification text, trip addresses, coordinates, LLM content, ride action, or automatic calibration is introduced.
- Clearing Driver Operations data continues to delete the encrypted file and its key.

## Verification
CI is the source of truth for compilation, unit tests, and debug APK assembly. Physical-device migration and encrypted-file round-trip verification remain required.
