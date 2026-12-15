# External Provider Access Gate

## Current state

**VERIFIED:** Groq and Gemini client adapters exist in the Android source and make direct HTTPS requests from the device when called.

**VERIFIED:** The product decisions require intelligence processing inside Egypt and a 100% zero-cost operating policy. A locally entered provider key does not prove either condition and does not constitute approval.

**PROPOSED / BLOCKED:** External Groq/Gemini access remains disabled until all three conditions are evidenced:
1. Processing and applicable data handling are verified to remain inside Egypt.
2. The exact intended usage is guaranteed to cost zero, including model discovery and chat generation.
3. MOSAAB explicitly approves enabling the provider path.

## Runtime enforcement

- The policy defaults all approval evidence to false.
- Catalog discovery and chat generation fail before URL construction or request-body creation.
- The HTTP boundary checks the same policy again, so a future caller cannot bypass the gate by calling the transport layer.
- A saved provider key or previously selected model is not loaded as an active LLM configuration while the gate is closed.
- The app therefore uses the deterministic on-device assistant; message and history persistence remains local.
- The settings panel does not offer provider testing or model activation while access is blocked. Existing encrypted keys can be deleted locally.

## Tests

ExternalProviderAccessPolicyTest verifies the default-closed policy, the requirement for all approval conditions, and that catalog/chat calls are rejected before reaching the network boundary.

## Enablement checklist

Do not change the default approval values until source-backed evidence and explicit approval exist for location and zero-cost requirements. A free-tier label alone is not sufficient evidence of guaranteed free operation.
