package com.mosaabai.fleetcommander.notifications

/**
 * Which apps the accessibility reader may read.
 *
 * Uber and DiDi are the defaults, and DiDi covers the Wasalny and Flex systems
 * inside it. Extra apps stay a setting, so adding one needs no new build.
 */
object RideIntakePolicy {

    private val packagePattern = Regex("""^[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z][a-zA-Z0-9_]*)+$""")

    val defaultPackages: Set<String> = setOf(
        RideProvider.UBER.packageName,
        RideProvider.DIDI.packageName,
    )

    /**
     * Normalizes a configured package name, but only one the app can actually read:
     * anything outside [defaultPackages] is rejected, never added.
     */
    fun normalizePackage(raw: String?): String? {
        val trimmed = raw?.trim()?.lowercase() ?: return null
        if (trimmed.isEmpty() || trimmed.length > 120) return null
        if (!packagePattern.matches(trimmed)) return null
        return trimmed.takeIf { it in defaultPackages }
    }

    /**
     * The readable set is closed: Uber and DiDi, and nothing else. A wider set
     * would widen the screen-reading surface for no gain, because a package the
     * app cannot resolve to a provider yields no offer anyway.
     */
    fun allowedPackages(): Set<String> = defaultPackages

    /** Resolves the source app for a package; the card badge decides the system. */
    fun providerFor(packageName: String?): RideProvider? {
        val normalized = packageName?.trim()?.lowercase() ?: return null
        return RideProvider.fromPackageName(normalized)
    }
}
