package com.mosaabai.fleetcommander

import android.app.Application
import com.mosaabai.fleetcommander.safety.FleetCrashGuardian
import com.mosaabai.fleetcommander.settings.VehicleSetup
import com.mosaabai.fleetcommander.settings.VehicleSetupDocument
import com.mosaabai.fleetcommander.settings.VehicleSetupStore

/**
 * Installs the crash log before any screen is composed, so a failure during
 * startup is recorded instead of disappearing with the process.
 */
class FleetCommanderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { FleetCrashGuardian.install(this) }
        runCatching { seedVehicleProfile() }
    }

    /**
     * The captain's own figures, written once so the first offer he reads gets a
     * verdict instead of «بيانات ناقصة».
     *
     * These are the numbers he gave: net 1000 a shift over 8 hours, 500 rent, gas
     * at 15.50 a cubic metre and 11 km to the cubic metre, 200 km allowed. Nothing
     * here is measured per offer; he can change all of it in «ملف السيارة», and a
     * profile he already saved is never overwritten.
     */
    private fun seedVehicleProfile() {
        val store = VehicleSetupStore(this)
        if (store.load() != null) return
        store.save(VehicleSetupDocument(setup = VehicleSetup.DEFAULTS, savedAtEpochMillis = System.currentTimeMillis()))
    }
}
