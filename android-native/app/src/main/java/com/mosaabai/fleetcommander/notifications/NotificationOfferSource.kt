package com.mosaabai.fleetcommander.notifications

/**
 * Which surface an offer came from: the driver app's screen or its notification.
 *
 * The two surfaces carry different amounts of data, and a verdict built from a
 * notification has to say so, because the driver is reading it while another
 * app is in front of him. The origin travels in the event id, written by the
 * service that owns the surface: the accessibility service writes [SCREEN_ID_PREFIX]
 * and the notification listener writes [ID_PREFIX]. Nothing is inferred from the
 * text of the offer.
 */
object NotificationOfferSource {

    /** Written by the notification listener; a hashed fingerprint follows it. */
    const val ID_PREFIX = "notification-"

    /** Written by the accessibility service; a hashed fingerprint follows it. */
    const val SCREEN_ID_PREFIX = "screen-"

    private const val MAX_ID_CHARS = 128

    /** The id the notification listener persists, so a reposted notification keeps one id. */
    fun idFor(fingerprint: String): String = (ID_PREFIX + fingerprint).take(MAX_ID_CHARS)

    fun isNotificationSourced(event: RideOfferEvent): Boolean = event.id.startsWith(ID_PREFIX)

    fun isScreenSourced(event: RideOfferEvent): Boolean = event.id.startsWith(SCREEN_ID_PREFIX)
}
