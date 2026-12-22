package com.mosaabai.fleetcommander.notifications

import android.accessibilityservice.AccessibilityService
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CancellationException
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
 * Reads a bounded text snapshot only while Uber Driver or DiDi Captain is the active package.
 * It does not take screenshots, retain raw text, inspect other apps, or click controls.
 */
class RideOfferAccessibilityService : AccessibilityService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val eventThrottle = AccessibilityEventThrottle()
    private lateinit var ingestor: RideOfferEventIngestor
    private val offerFingerprintGate = OfferFingerprintGate()

    override fun onServiceConnected() {
        super.onServiceConnected()
        ingestor = RideOfferEventIngestor(applicationContext)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        event ?: return
        if (!AccessibilityScreenConsent.hasCurrentConsent(applicationContext)) {
            offerFingerprintGate.reset()
            return
        }
        val signal = when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> AccessibilityEventThrottle.Signal.WINDOW_STATE_CHANGED
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED -> AccessibilityEventThrottle.Signal.WINDOW_CONTENT_CHANGED
            else -> AccessibilityEventThrottle.Signal.OTHER
        }
        if (!eventThrottle.shouldProcess(signal, SystemClock.elapsedRealtime())) return

        val sourcePackage = event.packageName?.toString() ?: run {
            offerFingerprintGate.reset()
            return
        }
        val provider = RideProvider.fromPackageName(sourcePackage) ?: run {
            offerFingerprintGate.reset()
            return
        }
        if (!::ingestor.isInitialized) return

        // Keep the bounded tree read and parse inside the consent critical section.
        // A successful revoke therefore cannot return while a new screen read is active.
        val parsed = AccessibilityScreenConsent.withCurrentConsent(applicationContext) {
            val root = runCatching { rootInActiveWindow }.getOrNull()
                ?: return@withCurrentConsent null
            try {
                val rootPackage = runCatching { root.packageName?.toString() }.getOrNull()
                if (rootPackage != provider.packageName) {
                    return@withCurrentConsent null
                }
                val visibleText = collectBoundedText(root)
                if (visibleText.isBlank()) return@withCurrentConsent null

                RideOfferParser.parse(
                    sourcePackage = provider.packageName,
                    title = null,
                    body = visibleText,
                    receivedAtEpochMillis = System.currentTimeMillis(),
                    stableId = "screen-pending",
                    screenContext = true,
                )
            } finally {
                runCatching { root.recycle() }
            }
        } ?: run {
            offerFingerprintGate.reset()
            return
        }

        val offerFingerprint = semanticFingerprint(parsed)
        if (!offerFingerprintGate.markIfChanged(offerFingerprint)) return

        serviceScope.launch {
            try {
                ingestor.appendAndPublish(
                    parsed.copy(id = "screen-${offerFingerprint.take(112)}"),
                    requireScreenConsent = true,
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Let an unchanged visible offer retry after a transient local-ingestion failure.
                // Compare-and-set prevents an older failure from clearing a newer fingerprint.
                offerFingerprintGate.retryAfterFailure(offerFingerprint)
            }
        }
    }

    override fun onInterrupt() {
        offerFingerprintGate.reset()
    }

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

        try {
            while (nodes.isNotEmpty() && visited < MAX_NODES && result.length < MAX_TEXT_CHARS) {
                val node = nodes.removeLast()
                visited += 1
                try {
                    // Window contents can change while traversing. Fail closed on stale nodes.
                    val isPasswordNode = runCatching { node.isPassword }.getOrDefault(true)
                    if (!isPasswordNode) {
                        // Bound each framework CharSequence before materializing it as a String.
                        appendDistinct(runCatching { node.text }.getOrNull(), seen, result)
                        appendDistinct(runCatching { node.contentDescription }.getOrNull(), seen, result)
                    }
                    val childCount = runCatching {
                        if (isPasswordNode) 0 else node.childCount
                    }.getOrDefault(0)
                    val childrenToEnqueue = AccessibilityNodeTraversalPolicy.childrenToEnqueue(
                        isPasswordNode = isPasswordNode,
                        childCount = childCount,
                        visitedCount = visited,
                        queuedCount = nodes.size,
                        maximumNodes = MAX_NODES,
                    )
                    for (index in 0 until childrenToEnqueue) {
                        runCatching { node.getChild(index) }.getOrNull()?.let(nodes::addLast)
                    }
                } finally {
                    if (node !== root) runCatching { node.recycle() }
                }
            }
        } finally {
            while (nodes.isNotEmpty()) runCatching { nodes.removeLast().recycle() }
        }
        return result.toString().take(MAX_TEXT_CHARS)
    }

    private fun appendDistinct(value: CharSequence?, seen: MutableSet<String>, result: StringBuilder) {
        value ?: return
        val boundedValue = value.subSequence(0, minOf(value.length, MAX_TEXT_CHARS)).toString()
        val clean = boundedValue
            .replace(Regex("""\s+"""), " ")
            .trim()
            .takeIf { it.isNotBlank() }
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
