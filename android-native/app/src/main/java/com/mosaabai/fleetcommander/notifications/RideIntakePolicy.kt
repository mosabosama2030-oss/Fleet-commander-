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

    /** A package name is accepted only when it is a plain, well-formed identifier. */
    fun normalizePackage(raw: String?): String? {
        val trimmed = raw?.trim()?.lowercase() ?: return null
        if (trimmed.isEmpty() || trimmed.length > 120) return null
        if (!packagePattern.matches(trimmed)) return null
        if (trimmed in defaultPackages) return null
        return trimmed
    }

    fun allowedPackages(extraPackages: Set<String> = emptySet()): Set<String> = buildSet {
        addAll(defaultPackages)
        extraPackages.mapNotNullTo(this) { normalizePackage(it) }
    }

    /** Resolves the source app for a package; the card badge decides the system. */
    fun providerFor(packageName: String?): RideProvider? {
        val normalized = packageName?.trim()?.lowercase() ?: return null
        return RideProvider.fromPackageName(normalized)
    }
}
