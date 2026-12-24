package com.mosaabai.fleetcommander.ui

/**
 * Fail closed for an external LLM selection unless:
 * - Human Director external-processing consent is recorded; and
 * - the selected provider key has an explicit, encrypted Free-tier-only attestation.
 *
 * The app cannot independently verify the provider account's billing state.
 */
internal fun effectiveActiveLlmConfiguration(
    configured: ActiveLlmConfiguration?,
    externalProviderAccessApproved: Boolean,
): ActiveLlmConfiguration? =
    configured.takeIf { externalProviderAccessApproved && it?.freeTierOnlyAttested == true }
