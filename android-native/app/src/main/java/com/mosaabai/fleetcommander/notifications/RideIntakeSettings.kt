package com.mosaabai.fleetcommander.notifications

/**
 * The intake allowlist: Uber and DiDi, and nothing else.
 *
 * Wasalny and Flex ride inside the DiDi app, so no extra package is needed, and the
 * screen-reading surface stays closed to anything the app cannot resolve to a
 * provider. Keeping it a fixed set also means a settings write can never widen it.
 */
object RideIntakeSettings {
    fun allowedPackages(): Set<String> = RideIntakePolicy.allowedPackages()

    fun providerFor(packageName: String?): RideProvider? = RideIntakePolicy.providerFor(packageName)
}
