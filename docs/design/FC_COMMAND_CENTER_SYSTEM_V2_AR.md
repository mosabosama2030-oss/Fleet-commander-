# Fleet Commander — Premium Command Center Design System v2

**Status:** PROPOSED implementation candidate. The web stylesheet and Android assistant components are being updated on a feature branch; the complete Android operating shell is deliberately not changed in this task because active domain PRs own overlapping files.

## 1. Design intent

Fleet Commander is the personal command center of an individual Cairo ride-hailing captain. The interface should feel like a modern automotive operations cockpit: precise, calm under pressure, confident, high-contrast, and fast to scan. It is not a fleet-management dashboard and must not introduce manager, dispatcher, or multi-driver workflows.

**Direction: Premium Command Center.** A deep graphite/navy canvas, layered blue-black surfaces, restrained glass treatment, a clear turquoise action color, and violet reserved for assistant intelligence. Amber, green, and coral describe warning, verified success, and failure respectively. Effects support hierarchy; they must never compete with operational information.

## 2. Evidence and capability boundaries

| Claim | Classification | Design consequence |
|---|---|---|
| The product targets an individual Captain | VERIFIED — repository AGENTS.md | No multi-driver fleet administration or dispatcher screens |
| Arabic RTL is the primary interaction direction | VERIFIED — current PWA and Android source | RTL-first layout and logical CSS properties |
| The PWA currently has six static sections and no operational API/storage | VERIFIED — web/index.html, web/app.js, web/test_web.py | Keep existing navigation and honest disconnected states; do not imply data is live |
| Browser navigator.onLine only describes device network availability | VERIFIED — current web/app.js tooltip and implementation | Never label it as Fleet Commander server connectivity |
| Android native app has an active local-first operational UI | VERIFIED — current Compose sources | Native polish must not remove local functionality |
| Current root layout and multiple domain panels are modified by open PR #183; a driving panel is also touched by #175 | VERIFIED — GitHub changed-file lists checked for this task | Do not edit those overlapping files in this change |
| A complete native Command Center shell should share the same token system | PROPOSED | Follow-up after the domain PR stack is reconciled and reviewed |
| Actual readability on Cairo sunlight / mounted phone / OEM-specific displays | UNKNOWN — no device testing in this task | Physical-device and in-motion acceptance remain required |

Financial figures, live demand, GPS freshness, provider connectivity, and ride outcomes must come from verified application state. A blank, missing, stale, or unavailable value is not zero. Design must not turn a placeholder into a success state.

## 3. Visual language

### Palette

- **Canvas:** near-black blue graphite #071018.
- **Surfaces:** layered navy/teal charcoal from #0D1B25 to #142A36.
- **Primary action:** luminous turquoise #58E7D1, used sparingly.
- **Intelligence:** soft violet #A995FF, reserved for assistant-related elements.
- **Success:** mint #8FE0B8.
- **Warning:** warm amber #FFC777.
- **Failure:** coral #FF929F.
- **Text:** pale ice #EDF5F6; secondary text #C7D7DC; muted text #9DB1BA.

The exact cross-platform tokens live in FC_COMMAND_CENTER_TOKENS_V2.json. The Android-native equivalents live in FleetDesignSystem.kt.

### Typography and density

Use installed Arabic system fonts with fallbacks: IBM Plex Sans Arabic, Noto Sans Arabic, Tahoma, then system sans-serif. Do not fetch fonts from a CDN. Keep body text around 14px / 14sp, secondary text at a readable 12px / 12sp or larger where operationally important, and numbers visually prominent without inflating their meaning. Use tabular numerals for money, time, and distance when the component supports them.

### Surfaces and geometry

- Cards use 18–24px corner radii; large hero surfaces may reach 30px.
- Borders are low-contrast but visible; elevation is restrained and mostly expressed through surface layering.
- Glass/backdrop blur is a decorative enhancement only. A non-blurred fallback must remain fully legible.
- Primary controls should have at least 44px touch targets.
- Keep sections visually grouped and avoid card proliferation.

## 4. Web/PWA navigation and layout

The current six semantic page IDs and data attributes are contracts for the existing prototype: home, shift, trips, expenses, reports, and settings. The refresh changes styling only and must preserve all data-page / data-page-target hooks, labels, IDs, links, and JavaScript behavior.

On wide screens, use a right-hand fixed navigation rail, a translucent top bar, and a centered content area. On small screens, collapse the rail to a dismissible off-canvas menu with a full-screen backdrop; the content area must use the full width. Use CSS logical properties so RTL is not achieved by fragile left/right overrides.

## 5. Screen hierarchy

### Home / command overview

The first screen should communicate:
1. What section am I in?
2. What is the current confirmed system state?
3. What is the next safe action?

The current PWA has no authenticated operational account or connected backend. The visual design must therefore preserve the prototype and not add dashboard metrics, fake shift totals, revenue, live demand, GPS, or an “AI active” badge.

### Shift, trips, expenses, reports, settings

Use one consistent hierarchy across all six current pages:
- A small contextual eyebrow.
- A clear page title and concise explanatory sentence.
- A focused primary content panel.
- Supporting details in lower-emphasis surfaces.
- An explicit empty / disconnected / pending-decision status when data is not available.

Do not change business rules, fields, currencies, classifications, or record semantics through CSS.

### Assistant orb and settings (Android)

The orb remains driven by the existing AssistantOrbMode: IDLE, LISTENING, TRANSCRIBING, THINKING, SPEAKING, and ERROR. Animation is state-specific, subtle, and inactive while idle/error. Visible status text remains the source of meaning; color and motion are secondary.

Settings remain truthful about model/provider setup, voice input/output, language, local encrypted storage, and backup. A visual label must not imply a provider call, cloud sync, microphone listening, or unsupported device feature.

## 6. State system

| State | Visual treatment | Required text / rule |
|---|---|---|
| Available / ready | Neutral or turquoise accent | State must be backed by current app state |
| Device online | Muted/green connectivity dot | Explicitly says device connection, not server health |
| Device offline | Amber dot and text | Does not imply data was synced or queued |
| Not connected | Neutral outlined pill or empty state | Name the unavailable integration |
| Loading | Muted progress indicator | Do not show the final value yet |
| Verified success | Green accent plus text | Only after authoritative confirmation |
| Warning / human decision | Amber accent plus text | Include the decision or missing input |
| Error / rejected | Coral accent plus actionable text | Keep the user's data and retry conditions clear |
| Unknown / unavailable | Neutral muted treatment | Do not coerce unknown to zero |

Never rely on color alone. Statuses need a readable label and where appropriate an icon or assistive description.

## 7. Interaction and accessibility

- Arabic-first RTL with a coherent keyboard and screen-reader traversal order.
- Visible focus rings for keyboard users.
- Touch targets of at least 44×44 CSS px / Android dp where applicable.
- Text and controls must remain distinguishable at 200% zoom.
- Respect prefers-reduced-motion; no essential information may depend on animation.
- Avoid small captions for operationally important facts.
- Use labels and explicit state text; preserve existing accessibility semantics on the orb and settings switches.
- Do not add interaction that encourages a driver to read or type while the vehicle is moving.

## 8. Implementation scope and verification

This increment updates the PWA visual stylesheet, cross-platform token documentation, and two non-overlapping Android assistant components. It does not modify operational engines, economics, GPS services, accessibility ingestion, backend, APIs, storage, authentication, or data retention.

**Web acceptance:** existing static tests must continue to pass, including six section inventory, unique IDs, local-only assets, no new storage/network/location APIs, responsive breakpoints, and reduced-motion support.

**Android acceptance:** Kotlin unit tests and Debug assembly must pass on the exact PR head. Physical-device rendering, font availability, touch ergonomics, sunlight readability, and real-world driving acceptance remain separate checks unless explicitly performed and recorded.

**Next native step:** after PR #183 and related domain work are reconciled, apply this token system to the full Compose shell, navigation, shift, offer, driving, and operations panels in a separately reviewed change.
