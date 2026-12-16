# External Provider Access Gate

## Current state

**VERIFIED:** Groq and Gemini client adapters exist in the Android source and make direct HTTPS requests from the device when called.

**VERIFIED:** The product decisions require intelligence processing inside Egypt and a 100% zero-cost operating policy. A locally entered provider key does not prove either condition and does not constitute approval.

**BLOCKED:** External Groq/Gemini access remains disabled until all three conditions are evidenced:
1. Processing and applicable data handling are verified to remain inside Egypt.
2. The exact intended usage is guaranteed to cost zero, including model discovery and chat generation.
3. MOSAAB explicitly approves enabling the provider path.

## Runtime enforcement

- The policy defaults all approval evidence to false.
- Catalog discovery and chat generation fail before input validation, request-body creation, or network access.
- The HTTP boundary checks the same policy again, so a future caller cannot bypass the gate by calling the transport layer.
- A saved provider key is not approval and cannot activate external chat while the gate is closed.
- The settings screen can save a key into the encrypted local vault without testing it or sending it over the network; catalog discovery and model testing remain unavailable while the gate is closed.
- A previously selected provider/model is ignored by the chat route while the gate is closed, so the assistant uses deterministic on-device rules instead.
- No provider request is sent while the gate is closed.

## Tests

ExternalProviderAccessPolicyTest verifies the default-deny policy, all approval conditions, and that catalog/chat calls fail before reaching the network boundary.

## Enablement checklist

Do not change the default approval values until source-backed evidence and explicit approval exist for location and zero-cost requirements. A free-tier label alone is not sufficient evidence of guaranteed free operation.
