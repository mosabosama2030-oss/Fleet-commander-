package com.mosaabai.fleetcommander.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExternalPromptPrivacyPolicyTest {
    @Test
    fun blocksCommonDirectIdentifiersAndSecrets() {
        assertEquals("EMAIL_ADDRESS", ExternalPromptPrivacyPolicy.violationCode("راسلني على captain@example.com"))
        assertEquals("PHONE_NUMBER", ExternalPromptPrivacyPolicy.violationCode("رقمي 01012345678"))
        assertEquals("PHONE_NUMBER", ExternalPromptPrivacyPolicy.violationCode("رقمي ٠١٠١٢٣٤٥٦٧٨"))
        assertEquals("NATIONAL_ID", ExternalPromptPrivacyPolicy.violationCode("الرقم القومي 29001011234567"))
        assertEquals("NATIONAL_ID", ExternalPromptPrivacyPolicy.violationCode("الرقم القومي ٢٩٠٠١٠١١٢٣٤٥٦٧"))
        assertEquals("API_SECRET", ExternalPromptPrivacyPolicy.violationCode("gsk_abcdefghijklmnop123456"))
        assertEquals("PRECISE_COORDINATES", ExternalPromptPrivacyPolicy.violationCode("30.044400, 31.235700"))
    }

    @Test
    fun allowsOrdinaryNonIdentifyingOperationalQuestion() {
        assertNull(ExternalPromptPrivacyPolicy.violationCode("هل أقبل رحلة 160 جنيه لمسافة 23 كم؟"))
        assertNull(ExternalPromptPrivacyPolicy.violationCode("ما الفرق بين صافي الساعة وصافي الكيلومتر؟"))
    }
}
