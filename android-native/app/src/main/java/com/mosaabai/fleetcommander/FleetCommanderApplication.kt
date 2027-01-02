package com.mosaabai.fleetcommander

import android.app.Application
import com.mosaabai.fleetcommander.safety.FleetCrashGuardian

/**
 * Installs the crash log before any screen is composed, so a failure during
 * startup is recorded instead of disappearing with the process.
 */
class FleetCommanderApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        runCatching { FleetCrashGuardian.install(this) }
    }
}
