package com.mosaabai.fleetcommander.ui

/** Builds the persisted status from the real provider outcome, never from localized error text. */
internal fun providerResponseStorageStatus(providerName: String, succeeded: Boolean): String =
    if (succeeded) {
        "تم استلام رد $providerName وحفظ المحادثة محليًا."
    } else {
        "تعذر رد المزود؛ حُفظت رسالتك ورسالة الخطأ محليًا."
    }
