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
 * The service reads a bounded text snapshot only while Uber Driver or DiDi Captain is the
 * active package. It does not take screenshots, retain raw text, inspect other apps, or click
 * controls. Only structured RideOfferEvent fields are persisted by RideOfferEventIngestor.
 */
class RideOfferAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var ingestor: RideOfferEventIngestor
    private var lastOfferFingerprint: String? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        ingestor = RideOfferEventIngestor(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
            event.eventType != AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) return

        val sourcePackage = event.packageName?.toString() ?: return
        val provider = RideProvider.fromPackageName(sourcePackage) ?: return
        val root = rootInActiveWindow ?: return
        if (root.packageName?.toString() != provider.packageName) return

        val visibleText = collectBoundedText(root)
        if (visibleText.isBlank()) return

        val now = System.currentTimeMillis()
        val parsed = RideOfferParser.parse(
            sourcePackage = provider.packageName,
            title = null,
            body = visibleText,
            receivedAtEpochMillis = now,
            stableId = "screen-pending",
            screenContext = true,
        )
        if (parsed == null) {
            // Leaving an offer-like screen permits the same route/fare to be seen again later.
            lastOfferFingerprint = null
            return
        }

        // Hash normalized offer fields, not volatile animation/countdown text in the view tree.
        val offerFingerprint = semanticFingerprint(parsed)
        if (offerFingerprint == lastOfferFingerprint) return
        lastOfferFingerprint = offerFingerprint

        if (!::ingestor.isInitialized) return
        serviceScope.launch {
            runCatching {
                ingestor.appendAndPublish(parsed.copy(id = "screen-${offerFingerprint.take(112)}"))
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
            event.fareAmount?.let { java.lang.Double.toString(it) }.orEmpty(),
            event.currency.orEmpty(),
            event.distanceKm?.let { java.lang.Double.toString(it) }.orEmpty(),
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
