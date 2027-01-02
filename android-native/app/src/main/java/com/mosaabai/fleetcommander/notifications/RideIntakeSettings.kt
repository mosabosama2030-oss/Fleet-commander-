package com.mosaabai.fleetcommander.notifications

import android.content.Context

/**
 * Persisted intake configuration: any extra driver app the user adds, without a
 * new build. Uber and DiDi are always included.
 */
class RideIntakeSettings(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun extraPackages(): Set<String> =
        prefs.getStringSet(KEY_EXTRA_PACKAGES, emptySet())
            .orEmpty()
            .mapNotNull(RideIntakePolicy::normalizePackage)
            .toSet()

    fun addExtraPackage(raw: String?): Boolean {
        val normalized = RideIntakePolicy.normalizePackage(raw) ?: return false
        prefs.edit()
            .putStringSet(KEY_EXTRA_PACKAGES, extraPackages() + normalized)
            .apply()
        return true
    }

    fun allowedPackages(): Set<String> = RideIntakePolicy.allowedPackages(extraPackages())

    fun providerFor(packageName: String?): RideProvider? = RideIntakePolicy.providerFor(packageName)

    companion object {
        private const val PREFS_NAME = "fleet_commander_ride_intake"
        private const val KEY_EXTRA_PACKAGES = "extra_packages"
    }
}
