package com.mosaabai.fleetcommander.ai

/**
 * Human Director consent recorded in PR #172, comment 7962271554 (2026-12-22):
 * - processing outside Egypt is accepted for the connected free-tier provider services;
 * - the provider free-service terms are accepted;
 * - paid tiers, billing activation, and payment methods are NOT authorized.
 *
 * This consent opens only the provider network boundary. A separate, per-key
 * free-tier attestation is required before any model-generation request.
 */
internal data class ExternalProviderApproval(
    val processingOutsideEgyptAccepted: Boolean,
    val freeTierTermsAccepted: Boolean,
    val humanDirectorApproved: Boolean,
) {
    val isGranted: Boolean
        get() = processingOutsideEgyptAccepted &&
            freeTierTermsAccepted &&
            humanDirectorApproved
}

internal object ExternalProviderAccessPolicy {
    private val currentApproval = ExternalProviderApproval(
        processingOutsideEgyptAccepted = true,
        freeTierTermsAccepted = true,
        humanDirectorApproved = true,
    )

    val isApproved: Boolean
        get() = currentApproval.isGranted

    const val blockedMessage =
        "الاتصال الخارجي غير معتمد. لم يُرسل المفتاح أو أي محتوى إلى مزود خارجي."

    const val freeTierConfirmationRequiredMessage =
        "توقف الإرسال: أكّد أولًا من لوحة المزود أن هذا المفتاح على الخطة المجانية فقط، دون ربط فوترة أو تفعيل الدفع حسب الاستخدام. لا يستطيع التطبيق التحقق من حالة الفوترة لدى حسابك."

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

    fun requireFreeTierOnlyAttested(provider: LlmProvider, attested: Boolean) {
        if (!attested) {
            throw ProviderApiException(
                httpStatus = null,
                providerCode = "FREE_TIER_CONFIRMATION_REQUIRED",
                message = "$freeTierConfirmationRequiredMessage (${provider.displayName}).",
            )
        }
    }
}
