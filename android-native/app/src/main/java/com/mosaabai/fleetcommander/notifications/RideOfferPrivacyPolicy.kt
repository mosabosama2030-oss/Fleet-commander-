package com.mosaabai.fleetcommander.notifications

/**
 * The one rule this app enforces on everything it reads from a driver app:
 * only what the verdict needs is kept — fare, distance, and time.
 *
 * The rider's identity never is. A real offer card carries the pickup and
 * drop-off street addresses (building number, street, district, postal code),
 * which say where the rider lives or works. Those strings are held in memory
 * for the seconds a card is on screen, and from there they are never written,
 * never hashed into a stored id, and never handed to another store.
 *
 * Every persistence path goes through [forStorage], and the inbox codec cannot
 * represent a place name at all, so a later caller cannot put one back by
 * accident. A test asserts both.
 */
object RideOfferPrivacyPolicy {

    /** What may be stored, in the words the driver reads. */
    const val STORED_FIELDS_AR: String = "السعر والمسافة والدقايق والعمولة ونظام المنصة"

    /**
     * The form of an offer that is allowed to be written. Place names are
     * dropped; every number the verdict uses is kept as it was.
     */
    fun forStorage(event: RideOfferEvent): RideOfferEvent =
        if (!carriesRiderIdentity(event)) {
            event
        } else {
            event.copy(pickup = null, destination = null)
        }

    /** True when this offer still holds a rider place name. */
    fun carriesRiderIdentity(event: RideOfferEvent): Boolean =
        !event.pickup.isNullOrBlank() || !event.destination.isNullOrBlank()

    /**
     * The canonical text an offer id is derived from. Place names are left out,
     * so a stored id can never be turned back into an address.
     *
     * The trade-off is deliberate: two offers with the same fare, the same legs
     * and the same two durations now share a fingerprint. That only suppresses a
     * second identical-looking card; it never changes a verdict.
     */
    fun fingerprintInput(event: RideOfferEvent): String = listOf(
        event.provider.name,
        event.system.name,
        event.fareAmount?.let { java.lang.Double.toString(it) }.orEmpty(),
        event.currency.orEmpty(),
        event.pickupDistanceKm?.let { java.lang.Double.toString(it) }.orEmpty(),
        event.tripDistanceKm?.let { java.lang.Double.toString(it) }.orEmpty(),
        event.pickupEtaMinutes?.let { java.lang.Double.toString(it) }.orEmpty(),
        event.tripDurationMinutes?.let { java.lang.Double.toString(it) }.orEmpty(),
        event.distanceMeaning.name,
    ).joinToString("|")
}
