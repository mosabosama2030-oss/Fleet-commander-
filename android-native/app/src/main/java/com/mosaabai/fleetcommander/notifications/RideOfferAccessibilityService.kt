package com.mosaabai.fleetcommander.notifications

import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.ArrayDeque

/**
 * Explicitly enabled Android accessibility source.
 *
 * The service reads a bounded text snapshot only while a driver app the user
 * allowed is the active package. The allowlist is a setting, not a constant, so
 * a newly confirmed app (Wasalny) needs no new build.
 *
 * It does not take screenshots, retain raw text, inspect other apps, or click
 * controls. Only structured RideOfferEvent fields are persisted by
 * RideOfferEventIngestor.
 */
class RideOfferAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var ingestor: RideOfferEventIngestor
    private lateinit var intakeSettings: RideIntakeSettings
    private var lastOfferFingerprints: Set<String> = emptySet()

    override fun onServiceConnected() {
        super.onServiceConnected()
        intakeSettings = RideIntakeSettings(applicationContext)
        ingestor = RideOfferEventIngestor(applicationContext)
        applyIntakeFilter()
    }

    /**
     * Android filters events by the package list in the service info. Replacing it
     * from settings keeps the platform-side filter and the settings in one place.
     */
    fun refreshIntakeFilter() {
        if (::intakeSettings.isInitialized) applyIntakeFilter()
    }

    private fun applyIntakeFilter() {
        val info = serviceInfo ?: return
        info.packageNames = intakeSettings.allowedPackages().toTypedArray()
        serviceInfo = info
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val sourcePackage = event.packageName?.toString() ?: return
        if (!::intakeSettings.isInitialized) return
        val provider = intakeSettings.providerFor(sourcePackage) ?: return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != sourcePackage) return

        val visibleText = collectBoundedText(root)
        if (visibleText.isBlank()) return

        val now = System.currentTimeMillis()
        val parsedOffers = RideOfferParser.parseAll(
            provider = provider,
            sourcePackage = sourcePackage,
            title = null,
            body = visibleText,
            receivedAtEpochMillis = now,
            stableId = "screen",
            screenContext = true,
        )
        if (parsedOffers.isEmpty()) {
            // Leaving an offer-like screen permits the same route/fare to be seen again later.
            lastOfferFingerprints = emptySet()
            return
        }

        // A list screen shows several offers; each card is fingerprinted on its own
        // fields so animation and countdown text cannot re-publish the same offer.
        val current = parsedOffers.map { parsed -> semanticFingerprint(parsed) to parsed }
        val seen = lastOfferFingerprints
        lastOfferFingerprints = current.map { it.first }.toSet()
        if (!::ingestor.isInitialized) return

        current.filter { (fingerprint, _) -> fingerprint !in seen }.forEach { (fingerprint, parsed) ->
            serviceScope.launch {
                runCatching {
                    ingestor.appendAndPublish(parsed.copy(id = "screen-${fingerprint.take(112)}"))
                }
            }
        }
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun collectBoundedText(root: AccessibilityNodeInfo): String {
        val nodes = ArrayDeque<AccessibilityNodeInfo>()
        val seen = LinkedHashSet<String>()
        val result = StringBuilder()
        nodes.addLast(root)
        var visited = 0

        while (nodes.isNotEmpty() && visited < MAX_NODES && result.length < MAX_TEXT_CHARS) {
            val node = nodes.removeLast()
            visited += 1

            if (!node.isPassword) {
                appendDistinct(node.text?.toString(), seen, result)
                appendDistinct(node.contentDescription?.toString(), seen, result)
            }

            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(nodes::addLast)
            }
        }
        return result.toString().take(MAX_TEXT_CHARS)
    }

    private fun appendDistinct(value: String?, seen: MutableSet<String>, result: StringBuilder) {
        val clean = value
            ?.replace(Regex("""\s+"""), " ")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return
        if (!seen.add(clean)) return
        if (result.isNotEmpty()) result.append('\n')
        val remaining = MAX_TEXT_CHARS - result.length
        if (remaining > 0) result.append(clean.take(remaining))
    }

    private fun semanticFingerprint(event: RideOfferEvent): String {
        val canonical = listOf(
            event.provider.name,
            event.system.name,
            event.fareAmount?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.currency.orEmpty(),
            event.pickupDistanceKm?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.tripDistanceKm?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.pickupEtaMinutes?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.tripDurationMinutes?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.distanceMeaning.name,
            event.pickup.orEmpty().trim().lowercase(),
            event.destination.orEmpty().trim().lowercase(),
        ).joinToString("|")
        return MessageDigest.getInstance("SHA-256")
            .digest(canonical.toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }
    }

    companion object {
        private const val MAX_NODES = 220
        private const val MAX_TEXT_CHARS = 1_200
    }
}
