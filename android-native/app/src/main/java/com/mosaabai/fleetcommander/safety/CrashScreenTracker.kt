package com.mosaabai.fleetcommander.safety

/**
 * Which screen the user is looking at right now, so an uncaught exception can
 * be logged against the screen that caused it.
 */
object CrashScreenTracker {

    const val APP_SCREEN = "app"

    @Volatile
    private var current: String = APP_SCREEN

    fun enter(screen: String) {
        current = CrashLogEntry.sanitizeScreen(screen)
    }

    fun current(): String = current
}
