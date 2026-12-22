package com.mosaabai.fleetcommander.ui

/**
 * Fail closed for an external LLM selection whenever the provider policy is not approved.
 * A stored model/key may remain in the encrypted vault, but it must not become the active
 * response route while external access is disabled.
 */
internal fun effectiveActiveLlmConfiguration(
    configured: ActiveLlmConfiguration?,
    externalProviderAccessApproved: Boolean,
): ActiveLlmConfiguration? = configured.takeIf {
    externalProviderAccessApproved && it.freeTierOnlyAttested
}
