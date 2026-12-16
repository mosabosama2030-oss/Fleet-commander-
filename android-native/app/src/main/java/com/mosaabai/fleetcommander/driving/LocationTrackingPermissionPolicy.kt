package com.mosaabai.fleetcommander.driving

/**
 * App-level guard for user-started location tracking.
 *
 * Android 13+ can run a foreground service without POST_NOTIFICATIONS, but then its
 * ongoing notification is hidden from the notification drawer. Fleet Commander keeps
 * tracking disabled until that permission is granted so the driver can see the tracking
 * notice and its Stop action. Android 12L and earlier have no runtime notification gate.
 */
enum class LocationTrackingPermissionBlockReason {
    ALLOWED,
    LOCATION_PERMISSION_REQUIRED,
    NOTIFICATION_PERMISSION_REQUIRED,
    INVALID_API_LEVEL,
}

object LocationTrackingPermissionPolicy {
    const val NOTIFICATION_PERMISSION_API_LEVEL = 33

    fun evaluate(
        apiLevel: Int,
        fineLocationGranted: Boolean,
        coarseLocationGranted: Boolean,
        notificationsGranted: Boolean,
    ): LocationTrackingPermissionBlockReason {
        if (apiLevel < 1) return LocationTrackingPermissionBlockReason.INVALID_API_LEVEL

        if (!fineLocationGranted && !coarseLocationGranted) {
            return LocationTrackingPermissionBlockReason.LOCATION_PERMISSION_REQUIRED
        }

        if (apiLevel >= NOTIFICATION_PERMISSION_API_LEVEL && !notificationsGranted) {
            return LocationTrackingPermissionBlockReason.NOTIFICATION_PERMISSION_REQUIRED
        }

        return LocationTrackingPermissionBlockReason.ALLOWED
    }
}
