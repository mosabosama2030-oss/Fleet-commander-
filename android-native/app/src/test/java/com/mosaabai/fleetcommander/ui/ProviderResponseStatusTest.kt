package com.mosaabai.fleetcommander.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderResponseStatusTest {
    @Test
    fun successStatusIsShownOnlyForSuccessfulProviderResponse() {
        assertEquals(
            "تم استلام رد Groq وحفظ المحادثة محليًا.",
            providerResponseStorageStatus("Groq", succeeded = true),
        )
    }

    @Test
    fun failedProviderResponseNeverReportsSuccess() {
        // The helper receives a result flag, so HTTP error wording cannot change the outcome.
        assertEquals(
            "تعذر رد المزود؛ حُفظت رسالتك ورسالة الخطأ محليًا.",
            providerResponseStorageStatus("Gemini", succeeded = false),
        )
    }
}
