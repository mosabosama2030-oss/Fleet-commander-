package com.mosaabai.fleetcommander.driving

import org.junit.Assert.assertEquals
import org.junit.Test

class LocationTrackingPermissionPolicyTest {
    @Test
    fun locationPermissionIsAlwaysRequired() {
        assertEquals(
            LocationTrackingPermissionBlockReason.LOCATION_PERMISSION_REQUIRED,
            LocationTrackingPermissionPolicy.evaluate(
                apiLevel = 32,
                fineLocationGranted = false,
                coarseLocationGranted = false,
                notificationsGranted = true,
            ),
        )
        assertEquals(
            LocationTrackingPermissionBlockReason.LOCATION_PERMISSION_REQUIRED,
            LocationTrackingPermissionPolicy.evaluate(
                apiLevel = 36,
                fineLocationGranted = false,
                coarseLocationGranted = false,
                notificationsGranted = true,
            ),
        )
    }

    @Test
    fun coarseOrFineLocationIsSufficientWhenOtherRequiredPermissionsAreGranted() {
        assertEquals(
            LocationTrackingPermissionBlockReason.ALLOWED,
            LocationTrackingPermissionPolicy.evaluate(32, fineLocationGranted = true, coarseLocationGranted = false, notificationsGranted = false),
        )
        assertEquals(
            LocationTrackingPermissionBlockReason.ALLOWED,
            LocationTrackingPermissionPolicy.evaluate(36, fineLocationGranted = false, coarseLocationGranted = true, notificationsGranted = true),
        )
    }

    @Test
    fun android12LAndEarlierDoNotRequireRuntimeNotificationPermission() {
        assertEquals(
            LocationTrackingPermissionBlockReason.ALLOWED,
            LocationTrackingPermissionPolicy.evaluate(32, fineLocationGranted = true, coarseLocationGranted = false, notificationsGranted = false),
        )
    }

    @Test
    fun android13AndLaterRequireNotificationPermissionForVisibleTrackingNotice() {
        assertEquals(
            LocationTrackingPermissionBlockReason.NOTIFICATION_PERMISSION_REQUIRED,
            LocationTrackingPermissionPolicy.evaluate(33, fineLocationGranted = true, coarseLocationGranted = false, notificationsGranted = false),
        )
        assertEquals(
            LocationTrackingPermissionBlockReason.NOTIFICATION_PERMISSION_REQUIRED,
            LocationTrackingPermissionPolicy.evaluate(36, fineLocationGranted = false, coarseLocationGranted = true, notificationsGranted = false),
        )
        assertEquals(
            LocationTrackingPermissionBlockReason.ALLOWED,
            LocationTrackingPermissionPolicy.evaluate(33, fineLocationGranted = true, coarseLocationGranted = false, notificationsGranted = true),
        )
    }

    @Test
    fun invalidApiLevelFailsClosed() {
        assertEquals(
            LocationTrackingPermissionBlockReason.INVALID_API_LEVEL,
            LocationTrackingPermissionPolicy.evaluate(0, fineLocationGranted = true, coarseLocationGranted = true, notificationsGranted = true),
        )
        assertEquals(
            LocationTrackingPermissionBlockReason.INVALID_API_LEVEL,
            LocationTrackingPermissionPolicy.evaluate(-1, fineLocationGranted = true, coarseLocationGranted = true, notificationsGranted = true),
        )
    }
}
