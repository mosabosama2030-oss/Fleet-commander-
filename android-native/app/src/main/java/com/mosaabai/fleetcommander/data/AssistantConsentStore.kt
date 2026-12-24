package com.mosaabai.fleetcommander.data

import android.content.Context

/**
 * The captain's explicit consent to send ride-history aggregates to the live model.
 * Off by default, and any unreadable or unexpected stored value counts as off.
 * Written synchronously so a withdrawal is on disk before the next question is sent.
 */
class AssistantConsentStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences(FILE_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun isRideHistorySharingEnabled(): Boolean = try {
        preferences.getBoolean(KEY_SHARE_RIDE_HISTORY, false)
    } catch (_: ClassCastException) {
        false
    }

    /** Returns false when the value could not be persisted. */
    @Synchronized
    fun setRideHistorySharingEnabled(enabled: Boolean): Boolean =
        preferences.edit().putBoolean(KEY_SHARE_RIDE_HISTORY, enabled).commit()

    @Synchronized
    fun clear(): Boolean = preferences.edit().clear().commit()

    private companion object {
        const val FILE_NAME = "assistant_consent"
        const val KEY_SHARE_RIDE_HISTORY = "share_ride_history_with_live_model"
    }
}
