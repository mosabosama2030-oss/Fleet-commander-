package com.mosaabai.fleetcommander.notifications

import android.content.Context

/**
 * Versioned, explicit in-app consent for reading supported ride-app window text.
 * Bump CURRENT_DISCLOSURE_VERSION whenever the scope or data-use disclosure changes.
 */
internal object AccessibilityScreenConsent {
    const val CURRENT_DISCLOSURE_VERSION = 1

    private const val PREFERENCES_NAME = "fleet_commander_accessibility_consent"
    private const val KEY_ACCEPTED_DISCLOSURE_VERSION = "accepted_disclosure_version"

    fun hasCurrentConsent(context: Context): Boolean = runCatching {
        val storedVersion = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACCEPTED_DISCLOSURE_VERSION, 0)
        isAcceptedVersion(storedVersion)
    }.getOrDefault(false)

    fun grantCurrentConsent(context: Context): Boolean = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_ACCEPTED_DISCLOSURE_VERSION, CURRENT_DISCLOSURE_VERSION)
            .commit()
    }.getOrDefault(false)

    fun revokeConsent(context: Context): Boolean = runCatching {
        context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ACCEPTED_DISCLOSURE_VERSION)
            .commit()
    }.getOrDefault(false)

    internal fun isAcceptedVersion(storedVersion: Int): Boolean =
        storedVersion == CURRENT_DISCLOSURE_VERSION
}
