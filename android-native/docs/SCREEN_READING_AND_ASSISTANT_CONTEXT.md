# Screen Reading and Operational Assistant Context

## Implemented source boundary

Fleet Commander now has two device-local ride-offer intake sources:

1. `RideOfferNotificationListenerService` reads notifications from the provider allowlist.
2. `RideOfferAccessibilityService` is an optional Android AccessibilityService. Android requires the driver to enable it explicitly in Accessibility settings.

Both sources call `RideOfferEventIngestor`. The ingestor hydrates the monotonic event-time floor from the encrypted inbox, appends parsed fields, and publishes only after persistence succeeds.

## Accessibility scope

The service is configured for these packages only:

- `com.ubercab.driver`
- `com.didiglobal.driver`

It listens only for window-state and window-content changes, reads a bounded tree snapshot (up to 220 nodes / 1,200 characters), skips password nodes, and applies an additional runtime package check. The parser accepts an implicit screen offer only when it finds a fare, a distance, and a pickup/drop-off or accept/confirm marker. Explicit offer phrases remain supported.

The service does not:

- capture screenshots or record video;
- inspect other applications;
- store the raw visible text or accessibility node tree;
- click, tap, accept, reject, or otherwise interact with driver-app controls;
- upload screen text, coordinates, or offer data to a remote service.

Raw text exists temporarily in process memory for parsing and is discarded after parsing. Only structured offer fields already defined by `RideOfferEvent` are saved in `RideOfferInboxStore`, protected by the existing Android Keystore AES-GCM envelope.

## Assistant context

When and only when an external LLM call is permitted by `ExternalProviderAccessPolicy`, the request may include a compact local context assembled by `FleetOperationalContext`:

- active-shift state and active elapsed minutes;
- a provider/fare/distance summary from an offer no older than 90 seconds;
- configured vehicle fuel, maintenance, and net-target assumptions.

It deliberately excludes pickup/destination strings, raw GPS coordinates, notification text, and credentials. Missing values remain absent; they are never converted to zero. Future-dated, stale, or provider/package-mismatched offers are excluded.

The existing external-provider approval gates remain closed unless all configured approvals are true. Adding this formatter does not enable Groq/Gemini, prove Egypt-only processing, or guarantee zero-cost usage.

## User control

The screen-reading card opens Android Accessibility settings. The driver must enable the named Fleet Commander service manually and can disable it again from the same Android settings page. The application reports the status when the user taps Refresh after returning.

## Validation and field-test limits

Automated checks cover parser eligibility, fresh-offer context filtering, privacy omission of route strings, missing-value behavior, and paused-shift time. Android CI can verify compilation and unit tests, but it cannot establish that each Uber/DiDi screen version exposes useful accessibility text.

Before relying on the reader, perform a manual acceptance test on the target handset:

1. Leave Fleet Commander disabled in Accessibility settings and confirm no screen events are received.
2. Enable Fleet Commander and open Uber Driver or DiDi Captain.
3. Confirm a visible offer is parsed into fare, distance, and route fields when those values are exposed by the app's accessibility tree.
4. Confirm an ordinary account/settings screen does not create a ride event.
5. Confirm no app control is clicked and no raw screen text appears in the durable inbox.
6. Disable the accessibility service and confirm further screen-derived events stop.

**Not verified by CI:** physical handset behavior, compatibility with current Uber/DiDi UI versions, Android vendor accessibility behavior, and real Cairo driving reliability. The service is an opt-in source, not a guarantee that every offer screen exposes parseable text.

The existing chat request path still sends the user's current prompt and the most recent eight conversation turns to the selected provider when (and only when) the external-provider policy permits it. The operational-context formatter does not add route addresses or coordinates, but it does not sanitize content that a driver previously typed into chat. Users should therefore treat external chat history separately from the formatter's restricted operational summary.
