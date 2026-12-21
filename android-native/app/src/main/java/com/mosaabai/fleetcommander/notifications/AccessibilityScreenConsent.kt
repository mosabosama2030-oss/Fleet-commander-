package com.mosaabai.fleetcommander.notifications

import android.content.Context

/**
 * Versioned, explicit in-app consent for reading supported ride-app window text.
 *
 * All reads, grants, revocations, and consent-bound intake work share one process lock.
 * The lock makes revocation wait for an in-flight bounded read or persistence/publication
 * section, so no such work can continue after revokeConsent returns successfully.
 */
internal object AccessibilityScreenConsent {
    const val CURRENT_DISCLOSURE_VERSION = 1

    private const val PREFERENCES_NAME = "fleet_commander_accessibility_consent"
    private const val KEY_ACCEPTED_DISCLOSURE_VERSION = "accepted_disclosure_version"

    private val consentLock = Any()

    fun hasCurrentConsent(context: Context): Boolean = withConsentLock {
        readCurrentConsent(context)
    }

    /**
     * Runs a short, synchronous operation only while the current disclosure is accepted.
     * Callers must not suspend or perform network work inside [action].
     */
    fun <T> withCurrentConsent(context: Context, action: () -> T): T? = withConsentLock {
        if (readCurrentConsent(context)) action() else null
    }

    fun grantCurrentConsent(context: Context): Boolean = withConsentLock {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_ACCEPTED_DISCLOSURE_VERSION, CURRENT_DISCLOSURE_VERSION)
                .commit()
        }.getOrDefault(false)
    }

    fun revokeConsent(context: Context): Boolean = withConsentLock {
        runCatching {
            context.applicationContext
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACCEPTED_DISCLOSURE_VERSION)
                .commit()
        }.getOrDefault(false)
    }

    internal fun withConsentLock(action: () -> Unit) {
        synchronized(consentLock) { action() }
    }

    private fun readCurrentConsent(context: Context): Boolean = runCatching {
        val storedVersion = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACCEPTED_DISCLOSURE_VERSION, 0)
        isAcceptedVersion(storedVersion)
    }.getOrDefault(false)

    internal fun isAcceptedVersion(storedVersion: Int): Boolean =
        storedVersion == CURRENT_DISCLOSURE_VERSION
}
