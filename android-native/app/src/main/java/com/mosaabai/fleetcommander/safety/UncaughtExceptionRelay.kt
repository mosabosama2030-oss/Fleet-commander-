package com.mosaabai.fleetcommander.safety

/**
 * The process-wide uncaught exception handler.
 *
 * It records the failure first and only then hands over to whatever handler was
 * installed before it, so the app still behaves as Android expects (the old
 * handler, normally the system one, ends the process) but the reason survives
 * on disk. A failure inside the recorder must never block that hand-over.
 */
class UncaughtExceptionRelay(
    private val recorder: (screen: String, error: Throwable) -> Unit,
    private val screenProvider: () -> String,
    private val delegate: (thread: Thread, error: Throwable) -> Unit,
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, error: Throwable) {
        try {
            recorder(screenProvider(), error)
        } catch (_: Throwable) {
            // Recording is best effort; the hand-over below is not.
        }
        delegate(thread, error)
    }
}
