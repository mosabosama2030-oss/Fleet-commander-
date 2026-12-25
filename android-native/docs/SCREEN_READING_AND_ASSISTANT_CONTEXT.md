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

## External assistant context boundary

The external LLM route deliberately sends **only the current prompt**:

- no previous conversation turns;
- no active shift details;
- no ride-offer/fare/distance records;
- no vehicle profile or financial assumptions;
- no pickup/destination strings, raw GPS coordinates, notification text, or credentials.

This keeps private local Fleet Commander records on the device. The user still must not type personal, identifying, sensitive, or confidential information into an external prompt.

`ExternalPromptPrivacyPolicy` blocks common patterns for email addresses, Egyptian mobile numbers, 14-digit national IDs, payment-card-like numbers, API secrets, and precise coordinate pairs. It is not a general-purpose classifier; it cannot reliably detect names, prose addresses, or every form of sensitive information.

## Provider consent and free-tier guard

Human Director consent to foreign processing and the provider free-service terms was recorded on 2026-12-22 in PR #172. A saved key can be used for model-catalog discovery. Actual model testing and chat generation remain disabled for a provider until the user separately attests, after checking the provider console, that the key belongs to a free-only account/project with billing disabled. The app cannot independently verify provider billing status. Changing/deleting the key or revoking the attestation disables the selected model.

Google's unpaid Gemini terms allow submitted content to be used to improve Google products and allow human review; they prohibit personal, confidential, and sensitive information. Groq's Free tier is rate-limited and differs from its pay-as-you-go Developer tier. The app does not enable paid fallback.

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
