package com.mosaabai.fleetcommander.ai

/**
 * External providers remain disabled until all three approval conditions are evidenced:
 * in-Egypt processing, guaranteed zero-cost use, and explicit Human Director approval.
 *
 * These values deliberately default to false. A locally stored API key is not approval.
 */
internal data class ExternalProviderApproval(
    val processingLocationInsideEgyptVerified: Boolean,
    val guaranteedFreeUsageVerified: Boolean,
    val humanDirectorApproved: Boolean,
) {
    val isGranted: Boolean
        get() = processingLocationInsideEgyptVerified &&
            guaranteedFreeUsageVerified &&
            humanDirectorApproved
}

internal object ExternalProviderAccessPolicy {
    private val currentApproval = ExternalProviderApproval(
        processingLocationInsideEgyptVerified = false,
        guaranteedFreeUsageVerified = false,
        humanDirectorApproved = false,
    )

    val isApproved: Boolean
        get() = currentApproval.isGranted

    const val blockedMessage =
        "الاتصال الخارجي غير معتمد حاليًا. يعمل Fleet Commander بالمساعد المحلي فقط؛ لن تُرسل المحادثات أو المفاتيح إلى أي مزود."

    fun isApproved(approval: ExternalProviderApproval): Boolean = approval.isGranted

    fun requireOpen() {
        if (!isApproved) {
            throw ProviderApiException(
                httpStatus = null,
                providerCode = "EXTERNAL_PROVIDER_ACCESS_BLOCKED",
                message = blockedMessage,
            )
        }
    }
}
