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
 * Reads notifications only from the explicitly allowlisted driver apps.
 * It persists parsed fields before publishing and never clicks or acts on the notification.
 */
class RideOfferNotificationListenerService : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ingestor by lazy(LazyThreadSafetyMode.SYNCHRONIZED) {
        RideOfferEventIngestor(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)
        val provider = RideProvider.fromPackageName(sbn.packageName) ?: return
        val extras = sbn.notification?.extras ?: return

        // Notification extras are supplied by other apps. Bound each CharSequence
        // before materializing strings or joining parts, and fail closed on parcel errors.
        val title = listOf(
            runCatching { extras.getCharSequence(Notification.EXTRA_TITLE) }.getOrNull(),
            runCatching { extras.getCharSequence(Notification.EXTRA_TITLE_BIG) }.getOrNull(),
        ).firstNotNullOfOrNull {
            RideOfferNotificationTextPolicy.boundedText(
                it,
                RideOfferNotificationTextPolicy.MAX_TITLE_CHARS,
            )
        }

        val bodyParts = buildList<CharSequence?> {
            add(runCatching { extras.getCharSequence(Notification.EXTRA_TEXT) }.getOrNull())
            add(runCatching { extras.getCharSequence(Notification.EXTRA_BIG_TEXT) }.getOrNull())
            add(runCatching { extras.getCharSequence(Notification.EXTRA_SUB_TEXT) }.getOrNull())
            runCatching {
                extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
                    ?.take(RideOfferNotificationTextPolicy.MAX_BODY_PARTS)
                    ?.let(::addAll)
            }
        }
        val body = RideOfferNotificationTextPolicy.joinBoundedBody(bodyParts)
        val parsed = RideOfferParser.parse(
            sourcePackage = provider.packageName,
            title = title,
            body = body,
            receivedAtEpochMillis = sbn.postTime,
            stableId = fingerprint(sbn.key, sbn.postTime),
        ) ?: return

        serviceScope.launch {
            runCatching { ingestor.appendAndPublish(parsed) }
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
