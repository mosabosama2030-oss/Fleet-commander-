package com.mosaabai.fleetcommander.driving

/**
 * Pure precondition gate for ACTION_START at the foreground-service boundary.
 *
 * Permission evaluation remains centralized in [LocationTrackingPermissionPolicy].
 * This second gate binds that result to the required active-shift identity before
 * the service may create a shift snapshot, foreground notification, or GPS request.
 */
internal enum class LocationServiceStartBlockReason {
    PERMISSION_POLICY_BLOCKED,
    ACTIVE_SHIFT_REQUIRED,
}

internal sealed interface LocationServiceStartDecision {
    data class Allowed(val shiftId: String) : LocationServiceStartDecision

    data class Blocked(
        val reason: LocationServiceStartBlockReason,
        val permissionBlockReason: LocationTrackingPermissionBlockReason? = null,
    ) : LocationServiceStartDecision
}

internal object LocationServiceStartGate {
    fun evaluate(
        permissionBlockReason: LocationTrackingPermissionBlockReason,
        requestedShiftId: String?,
    ): LocationServiceStartDecision {
        if (permissionBlockReason != LocationTrackingPermissionBlockReason.ALLOWED) {
            return LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.PERMISSION_POLICY_BLOCKED,
                permissionBlockReason = permissionBlockReason,
            )
        }

        val shiftId = requestedShiftId?.takeIf { it.isNotBlank() }
            ?: return LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.ACTIVE_SHIFT_REQUIRED,
            )

        return LocationServiceStartDecision.Allowed(shiftId)
    }
}
