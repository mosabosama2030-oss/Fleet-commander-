package com.mosaabai.fleetcommander.safety

import android.content.Context
import android.os.Process
import kotlin.system.exitProcess

/**
 * Wires the two safety nets of the app:
 *
 * 1. every screen renders inside a boundary that shows Arabic text instead of an
 *    empty screen (see `ScreenErrorBoundary` in the ui package);
 * 2. an exception that escapes everything still leaves a line in the crash log
 *    before the process dies.
 *
 * Nothing here may throw into startup: a broken log must never be the reason the
 * app fails to open.
 */
object FleetCrashGuardian {

    @Volatile
    private var installed = false

    @Volatile
    private var store: CrashLogStore? = null

    fun install(context: Context) {
        if (installed) return
        installed = true
        val application = context.applicationContext ?: context
        val logStore = storeFor(application)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        val delegate: (Thread, Throwable) -> Unit = { thread, error ->
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                // No system handler to hand over to: keep Android's usual outcome.
                Process.killProcess(Process.myPid())
                exitProcess(10)
            }
        }
        Thread.setDefaultUncaughtExceptionHandler(
            UncaughtExceptionRelay(
                recorder = { screen, error -> logStore.record(screen, error) },
                screenProvider = { CrashScreenTracker.current() },
                delegate = delegate,
            ),
        )
    }

    /** The one crash log shared by the application and every screen. */
    fun storeFor(context: Context): CrashLogStore {
        store?.let { return it }
        val created = CrashLogStore.forContext(context.applicationContext ?: context)
        store = created
        return created
    }

    fun store(): CrashLogStore? = store
}
