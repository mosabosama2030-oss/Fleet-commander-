package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationServiceStartGateTest {
    @Test
    fun missingLocationPermissionBlocksServiceStartBeforeShiftIdCanAuthorizeIt() {
        val permission = LocationTrackingPermissionPolicy.evaluate(
            apiLevel = 36,
            fineLocationGranted = false,
            coarseLocationGranted = false,
            notificationsGranted = true,
        )

        assertEquals(
            LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.PERMISSION_POLICY_BLOCKED,
                permissionBlockReason = LocationTrackingPermissionBlockReason.LOCATION_PERMISSION_REQUIRED,
            ),
            LocationServiceStartGate.evaluate(permission, requestedShiftId = "shift-123"),
        )
    }

    @Test
    fun missingAndroid13NotificationPermissionBlocksServiceStart() {
        val permission = LocationTrackingPermissionPolicy.evaluate(
            apiLevel = 33,
            fineLocationGranted = true,
            coarseLocationGranted = false,
            notificationsGranted = false,
        )

        assertEquals(
            LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.PERMISSION_POLICY_BLOCKED,
                permissionBlockReason = LocationTrackingPermissionBlockReason.NOTIFICATION_PERMISSION_REQUIRED,
            ),
            LocationServiceStartGate.evaluate(permission, requestedShiftId = "shift-123"),
        )
    }

    @Test
    fun invalidAndroidApiLevelFailsClosedAtServiceBoundary() {
        val permission = LocationTrackingPermissionPolicy.evaluate(
            apiLevel = 0,
            fineLocationGranted = true,
            coarseLocationGranted = true,
            notificationsGranted = true,
        )

        assertEquals(
            LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.PERMISSION_POLICY_BLOCKED,
                permissionBlockReason = LocationTrackingPermissionBlockReason.INVALID_API_LEVEL,
            ),
            LocationServiceStartGate.evaluate(permission, requestedShiftId = "shift-123"),
        )
    }

    @Test
    fun missingShiftIdBlocksOtherwisePermittedStart() {
        assertEquals(
            LocationServiceStartDecision.Blocked(
                reason = LocationServiceStartBlockReason.ACTIVE_SHIFT_REQUIRED,
            ),
            LocationServiceStartGate.evaluate(
                permissionBlockReason = LocationTrackingPermissionBlockReason.ALLOWED,
                requestedShiftId = null,
            ),
        )
    }

    @Test
    fun blankShiftIdBlocksOtherwisePermittedStart() {
        listOf("", " ", "\t", "\n").forEach { shiftId ->
            assertEquals(
                LocationServiceStartDecision.Blocked(
                    reason = LocationServiceStartBlockReason.ACTIVE_SHIFT_REQUIRED,
                ),
                LocationServiceStartGate.evaluate(
                    permissionBlockReason = LocationTrackingPermissionBlockReason.ALLOWED,
                    requestedShiftId = shiftId,
                ),
            )
        }
    }

    @Test
    fun validShiftIdAndAllowedPermissionProduceStartDecision() {
        assertEquals(
            LocationServiceStartDecision.Allowed("shift-123"),
            LocationServiceStartGate.evaluate(
                permissionBlockReason = LocationTrackingPermissionBlockReason.ALLOWED,
                requestedShiftId = "shift-123",
            ),
        )
    }

    @Test
    fun android12LNotificationExemptionStillAllowsValidStart() {
        val permission = LocationTrackingPermissionPolicy.evaluate(
            apiLevel = 32,
            fineLocationGranted = true,
            coarseLocationGranted = false,
            notificationsGranted = false,
        )

        assertEquals(LocationTrackingPermissionBlockReason.ALLOWED, permission)
        assertEquals(
            LocationServiceStartDecision.Allowed("shift-legacy"),
            LocationServiceStartGate.evaluate(permission, requestedShiftId = "shift-legacy"),
        )
    }
}
