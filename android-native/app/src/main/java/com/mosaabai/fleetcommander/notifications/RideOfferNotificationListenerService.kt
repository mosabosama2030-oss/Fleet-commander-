package com.mosaabai.fleetcommander.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest

/**
 * Reads only notifications from the explicitly allowlisted driver apps.
 * It never clicks notifications, accepts/rejects offers, or forwards content off-device.
 */
class RideOfferNotificationListenerService : NotificationListenerService() {
    private var serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val inboxStore by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RideOfferInboxStore(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)
        val provider = RideProvider.fromPackageName(sbn.packageName) ?: return
        val extras = sbn.notification?.extras ?: return

        val title = listOfNotNull(
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString(),
            extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString(),
        ).firstOrNull()

        val bodyParts = buildList {
            extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.let(::add)
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.let(::add)
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.let(::add)
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                ?.filterNotNull()
                ?.map(CharSequence::toString)
                ?.let(::addAll)
        }
        val body = bodyParts.distinct().joinToString("\n").take(1_000)
        val event = RideOfferParser.parse(
            sourcePackage = provider.packageName,
            title = title,
            body = body,
            receivedAtEpochMillis = sbn.postTime,
            stableId = fingerprint(sbn.key, sbn.postTime),
        ) ?: return

        serviceScope.launch {
            runCatching {
                inboxStore.append(event)
            }.onSuccess {
                RideOfferEventBus.publish(event)
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun fingerprint(notificationKey: String, postedAtEpochMillis: Long): String =
        MessageDigest.getInstance("SHA-256")
            .digest((notificationKey + "|" + postedAtEpochMillis).toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
}
