package com.mosaabai.fleetcommander.notifications

/**
 * Keeps a price-less notification card from becoming noise.
 *
 * A notification that carries no fare still deserves a card — it tells the driver
 * the offer arrived — but only one such card every [WINDOW_MILLIS]. A card that
 * does carry a price always shows, and it resets the window, because the driver
 * just got real information.
 */
object NotificationCardThrottle {
    const val WINDOW_MILLIS = 30_000L

    fun shouldShow(
        nowMillis: Long,
        lastPriceLessCardAtMillis: Long?,
        isPriceLess: Boolean,
    ): Boolean {
        if (nowMillis <= 0L) return false
        if (!isPriceLess) return true
        val last = lastPriceLessCardAtMillis ?: return true
        if (last <= 0L || nowMillis < last) return true
        return nowMillis - last >= WINDOW_MILLIS
    }
}
