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
import com.mosaabai.fleetcommander.diagnostics.OfferReaderErrorLog

/**
 * Reads notifications only from the explicitly allowlisted driver apps.
 * It persists parsed fields before publishing and never clicks or acts on the notification.
 *
 * The id it writes carries the surface ([NotificationOfferSource.ID_PREFIX]), so the
 * verdict that comes from a notification can say so while the driver is in another app.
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
        val parsed = RideOfferParser.parse(
            sourcePackage = provider.packageName,
            title = title,
            body = body,
            receivedAtEpochMillis = sbn.postTime,
            stableId = NotificationOfferSource.idFor(fingerprint(sbn.key, sbn.postTime)),
        ) ?: return

        // A notification prints its minutes without a distance; the hourly verdict
        // needs them, so they are read here and travel with the offer.
        val offer = NotificationOfferTimeFacts.enrich(parsed, title, body)

        serviceScope.launch {
            runCatching { ingestor.appendAndPublish(offer) }
                .onFailure { error -> OfferReaderErrorLog.record("notification", error.toString()) }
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
