package com.mosaabai.fleetcommander.ai

/**
 * Decides whether a provider key can only be stored locally or may also trigger
 * a metadata-only model catalog lookup.
 *
 * This helper never opens the external-provider gate. Its caller must supply the
 * current approval state from ExternalProviderAccessPolicy.
 */
internal object ProviderKeyDiscoveryPolicy {
    enum class Decision {
        INVALID_KEY,
        SAVE_LOCALLY_ONLY,
        SAVE_THEN_DISCOVER,
    }

    fun decide(apiKey: String, externalAccessApproved: Boolean): Decision {
        if (apiKey.isBlank() || apiKey != apiKey.trim()) return Decision.INVALID_KEY
        return if (externalAccessApproved) {
            Decision.SAVE_THEN_DISCOVER
        } else {
            Decision.SAVE_LOCALLY_ONLY
        }
    }
}
