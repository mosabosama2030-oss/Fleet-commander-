package com.mosaabai.fleetcommander.notifications

import android.content.Context

/**
 * Versioned, explicit in-app consent for reading supported ride-app window text.
 *
 * All reads, grants, revocations, and consent-bound intake work share one process lock.
 * A generation token binds each parsed snapshot to the exact consent grant that authorized
 * its read, preventing queued work from crossing a revoke/regrant boundary.
 */
internal object AccessibilityScreenConsent {
    const val CURRENT_DISCLOSURE_VERSION = 1

    private const val PREFERENCES_NAME = "fleet_commander_accessibility_consent"
    private const val KEY_ACCEPTED_DISCLOSURE_VERSION = "accepted_disclosure_version"

    private val consentLock = Any()
    private val generationGate = ConsentGenerationGate()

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

    /**
     * Captures the grant generation atomically with a consent-authorized screen read.
     * The returned generation must be supplied to the final persistence operation.
     */
    fun <T> withCurrentConsentAndGeneration(
        context: Context,
        action: (generation: String) -> T,
    ): T? = withConsentLock {
        if (!readCurrentConsent(context)) {
            null
        } else {
            action(generationGate.current())
        }
    }

    /**
     * Executes [action] only if [expectedGeneration] is still the current accepted grant.
     * Keep the action short and synchronous; this is used around encrypted append + publish.
     */
    fun <T> withCurrentConsentForGeneration(
        context: Context,
        expectedGeneration: String,
        action: () -> T,
    ): T? = withConsentLock {
        if (!readCurrentConsent(context)) {
            null
        } else {
            generationGate.runIfCurrent(expectedGeneration, action)
        }
    }

    /** True only while the same accepted grant that authorized a read is still current. */
    fun hasCurrentConsentGeneration(context: Context, expectedGeneration: String): Boolean =
        withConsentLock {
            readCurrentConsent(context) && generationGate.isCurrent(expectedGeneration)
        }

    fun grantCurrentConsent(context: Context): Boolean = withConsentLock {
        val saved = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .putInt(KEY_ACCEPTED_DISCLOSURE_VERSION, CURRENT_DISCLOSURE_VERSION)
                .commit()
        }.getOrDefault(false)

        generationGate.rotateAfterSuccessfulCommit(saved)
        saved
    }

    fun revokeConsent(context: Context): Boolean = withConsentLock {
        val saved = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
                .edit()
                .remove(KEY_ACCEPTED_DISCLOSURE_VERSION)
                .commit()
        }.getOrDefault(false)

        generationGate.rotateAfterSuccessfulCommit(saved)
        saved
    }

    internal fun <T> withConsentLock(action: () -> T): T =
        synchronized(consentLock) { action() }

    private fun readCurrentConsent(context: Context): Boolean = runCatching {
        val storedVersion = context.applicationContext
            .getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_ACCEPTED_DISCLOSURE_VERSION, 0)
        isAcceptedVersion(storedVersion)
    }.getOrDefault(false)

    internal fun isAcceptedVersion(storedVersion: Int): Boolean =
        storedVersion == CURRENT_DISCLOSURE_VERSION
}
