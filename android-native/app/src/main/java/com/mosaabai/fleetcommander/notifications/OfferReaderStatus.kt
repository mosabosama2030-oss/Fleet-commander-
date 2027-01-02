package com.mosaabai.fleetcommander.notifications

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import com.mosaabai.fleetcommander.settings.VehicleSetupCalculator
import com.mosaabai.fleetcommander.settings.VehicleSetupStore

/** Reads the phone's real switches. Nothing here is remembered or assumed. */
object OfferReaderStatus {

    fun snapshot(context: Context): OfferReaderInputs = OfferReaderInputs(
        accessibilityEnabled = accessibilityEnabled(context),
        notificationAccessEnabled = notificationAccessEnabled(context),
        overlayGranted = overlayGranted(context),
        notificationsGranted = notificationsGranted(context),
        serviceRunning = OfferVerdictService.isRunning,
        vehicleProfileReady = vehicleProfileReady(context),
    )

    fun accessibilityEnabled(context: Context): Boolean {
        val enabled = runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0) == 1
        }.getOrDefault(false)
        if (!enabled) return false
        val expected = ComponentName(context, RideOfferAccessibilityService::class.java)
        return enabledServices(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .any { it == expected }
    }

    fun notificationAccessEnabled(context: Context): Boolean {
        val expected = ComponentName(context, RideOfferNotificationListenerService::class.java)
        return enabledServices(context, "enabled_notification_listeners").any { it == expected }
    }

    fun overlayGranted(context: Context): Boolean =
        runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)

    fun notificationsGranted(context: Context): Boolean = runCatching {
        context.getSystemService(android.app.NotificationManager::class.java)
            ?.areNotificationsEnabled() ?: true
    }.getOrDefault(true)

    /** True only when the saved vehicle setup yields real numbers; an empty file stays not ready. */
    fun vehicleProfileReady(context: Context): Boolean = runCatching {
        val document = VehicleSetupStore(context.applicationContext).load() ?: return false
        VehicleSetupCalculator.assess(document.setup).ready
    }.getOrDefault(false)

    private fun enabledServices(context: Context, key: String): List<ComponentName> = runCatching {
        Settings.Secure.getString(context.contentResolver, key).orEmpty()
            .split(':')
            .mapNotNull(ComponentName::unflattenFromString)
    }.getOrDefault(emptyList())
}
