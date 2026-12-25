# External Provider Access and Free-Tier Policy

## Human Director decision — 2026-12-22

**VERIFIED:** MOSAAB explicitly approved external provider processing outside Egypt and acceptance of the providers' free-service terms, on the strict condition that no paid usage, payment method, billing activation, or paid upgrade is authorized. The decision is recorded in PR #172, comment [7962271554](https://github.com/mosabosama2030-oss/Fleet-commander-/pull/172#issuecomment-7962271554).

**VERIFIED:** `ExternalProviderAccessPolicy` records this consent and opens the external HTTP boundary for the narrow provider operations implemented by this app.

**NOT VERIFIED:** The app cannot query either provider's account billing tier using the supplied API key. The user must check the provider console and explicitly attest, separately for each key, that it is a free-only account/project with billing disabled. This attestation is stored in the encrypted provider vault and is false by default.

## Provider conditions and implications

### Google Gemini unpaid quota

- The Gemini API Free tier has limited model access and free input/output tokens; its contents may be used to improve Google products.
- Google's unpaid-service terms state that human reviewers may read, annotate, and process API inputs/outputs, and explicitly prohibit submitting sensitive, confidential, or personal information to unpaid services.
- A Gemini project linked to an active Cloud Billing account is treated as a Paid Service for API usage and may incur charges. Do not use a billing-enabled project or key under this project policy.
- Sources: [Gemini API pricing](https://ai.google.dev/gemini-api/docs/pricing), [Gemini API Additional Terms](https://ai.google.dev/gemini-api/terms), [API key security guidance](https://ai.google.dev/gemini-api/docs/api-key).

### Groq free tier

- Groq provides a rate-limited Free tier. Its Developer tier is pay-as-you-go, requires a payment method, and bills usage monthly or at progressive thresholds.
- Groq states that it does not use customer data to train its own models; the Trust Center says inputs/outputs may be stored for 30 days unless applicable zero-data-retention settings or other exceptions apply.
- Free-tier use may stop at account/model limits. Do not upgrade to Developer or configure any payment method for Fleet Commander.
- Sources: [Groq billing FAQs](https://console.groq.com/docs/billing-faqs), [Groq rate limits](https://console.groq.com/docs/rate-limits), [Groq Trust Center FAQ](https://trust.groq.com/faq).

## Runtime enforcement

1. External catalog discovery is permitted after a key is saved because the Human Director accepted foreign processing. The provider receives the API key to authenticate the catalog request; no conversation prompt is sent during catalog lookup.
2. Model generation is blocked unless the selected provider key has a separate `freeTierOnlyAttested` flag stored in the encrypted provider vault.
3. The checkbox is disabled until the relevant API key is saved. The app asks the user to verify the provider dashboard first. The app cannot independently inspect the provider billing account, so the attestation is a user declaration, not a provider-verified fact.
4. Replacing or deleting a key clears its free-tier attestation. Revoking the attestation also clears that provider's selected model.
5. No paid fallback, automatic upgrade, grounding, or payment action is implemented. At free-tier exhaustion or provider refusal, the request fails; the user must not enable billing to restore it.
6. The app does not send previous conversation turns, shift/offer data, vehicle settings, route strings, or coordinates to external chat. It sends only the current prompt, with one explicit exception: when the captain has turned on "إرسال إجماليات رحلاتي للنموذج الحي" in the assistant settings (off by default; Human Director decision 2026-12-24) and asks about his own earnings or performance, aggregate totals of his logged completed rides (counts, net totals, net per hour, distance; no IDs, zones, or timestamps) accompany the prompt. See `SCREEN_READING_AND_ASSISTANT_CONTEXT.md`.
7. `ExternalPromptPrivacyPolicy` blocks common direct-identifier patterns (email, Egyptian mobile numbers, 14-digit national IDs, payment-card-like Luhn-valid numbers, API secrets, and precise coordinate pairs). This is a limited pattern scanner, not a guarantee that a prompt contains no personal/confidential information.
8. The UI must warn users not to send names, addresses, phone numbers, personal records, account details, secrets, or confidential/sensitive information. The scanner does not reliably identify names, natural-language addresses, or every sensitive disclosure.

## Security boundary

- API keys remain in the AES-GCM encrypted Android Keystore-backed provider vault; they are sent only to the selected provider's API endpoints when the user saves/discovers or explicitly tests/uses a model.
- Direct mobile-client keys can be extracted from a compromised device. The current direct-to-provider design is for a personal trusted device, not a multi-user production distribution. Google recommends keeping API keys server-side for production clients.
- No key, prompt, provider response, or usage payload may be written to logs, GitHub, tests, or portable backups.

## Tests

- `ExternalProviderAccessPolicyTest`: recorded human consent, all consent limbs, free-tier attestation fail-closed behavior, rejection of external conversation history, and common PII rejection before network.
- `ExternalPromptPrivacyPolicyTest`: common identifier patterns and ordinary non-identifying operational questions.
- Existing provider catalog and HTTP guards continue to call `ExternalProviderAccessPolicy.requireOpen()`.

## Remaining limitations

- The app does not have provider account APIs or OAuth scopes to verify whether a specific Groq organization is on Free/Developer tier or whether a Gemini project has an active Cloud Billing account. A user attestation cannot technically prevent charges if account billing is later enabled or the attestation is false.
- Provider catalog metadata does not reliably declare which models are available under a particular free quota. Catalog presence is not a promise that a model is free, accessible, or available for the current account.
- Free quota limits and provider terms can change. Re-check the linked official terms before relying on availability.
- Android device validation and live provider-key validation remain separate from unit tests and must be marked NOT_RUN until actually executed.
