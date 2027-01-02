package com.mosaabai.fleetcommander.notifications

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Guards that keep the screen-reading path narrow: it talks to nothing on the
 * network, it asks for no permission the offer verdict does not need, and the
 * accessibility service is bound to the two driver apps and nothing else.
 *
 * These read the module sources, so they are skipped (not failed) when the test
 * runs without them.
 */
class OfferPathPrivacyGuardTest {

    private val mainDir: File? = sequenceOf(
        "src/main",
        "app/src/main",
        "android-native/app/src/main",
    ).map(::File).firstOrNull { it.isDirectory }

    @Test
    fun theOfferPathContainsNoNetworkingCode() {
        val main = mainDir ?: return
        val forbidden = listOf(
            "java.net.",
            "HttpURLConnection",
            "okhttp",
            "retrofit",
            "Socket(",
            "WebView",
        )
        val sources = listOf(
            File(main, "java/com/mosaabai/fleetcommander/notifications"),
            File(main, "java/com/mosaabai/fleetcommander/shift"),
        ).filter { it.isDirectory }.flatMap { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
        }
        assumeTrue("offer-path sources are not present in this working directory", sources.isNotEmpty())

        val offenders = sources.mapNotNull { file ->
            val text = file.readText()
            val hit = forbidden.firstOrNull { token -> text.contains(token) }
            hit?.let { "${file.name}: $it" }
        }

        assertTrue("the offer path must not reach the network: $offenders", offenders.isEmpty())
    }

    @Test
    fun theScreenReaderNeverLogsWhatItReads() {
        val main = mainDir ?: return
        val service = File(
            main,
            "java/com/mosaabai/fleetcommander/notifications/RideOfferAccessibilityService.kt",
        )
        assumeTrue("accessibility service source is not present", service.isFile)

        val text = service.readText()
        assertFalse(text.contains("android.util.Log"))
        assertFalse(text.contains("println("))
    }

    @Test
    fun theManifestAsksForNothingBeyondWhatTheFeaturesNeed() {
        val manifest = File(mainDir ?: return, "AndroidManifest.xml")
        assumeTrue("AndroidManifest.xml is not present", manifest.isFile)

        val root = parse(manifest).documentElement
        val permissions = children(root, "uses-permission")
            .mapNotNull { it.getAttribute("android:name").takeIf(String::isNotBlank) }
            .toSet()

        val mustNotBeThere = setOf(
            "android.permission.READ_CONTACTS",
            "android.permission.READ_SMS",
            "android.permission.READ_CALL_LOG",
            "android.permission.READ_PHONE_STATE",
            "android.permission.READ_EXTERNAL_STORAGE",
            "android.permission.WRITE_EXTERNAL_STORAGE",
            "android.permission.QUERY_ALL_PACKAGES",
            "android.permission.PACKAGE_USAGE_STATS",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.REQUEST_INSTALL_PACKAGES",
        )
        val found = mustNotBeThere.intersect(permissions)
        assertTrue("the offer path does not need these permissions: $found", found.isEmpty())

        assertTrue(
            "the overlay needs SYSTEM_ALERT_WINDOW",
            "android.permission.SYSTEM_ALERT_WINDOW" in permissions,
        )

        val application = children(root, "application").single()
        assertEquals("false", application.getAttribute("android:allowBackup"))
        assertEquals("false", application.getAttribute("android:usesCleartextTraffic"))
        assertEquals("false", application.getAttribute("android:debuggable").ifBlank { "false" })
    }

    @Test
    fun theAccessibilityServiceIsBoundToTheDriverAppsAndReadsTextOnly() {
        val config = File(mainDir ?: return, "res/xml/ride_offer_accessibility_service.xml")
        assumeTrue("accessibility service config is not present", config.isFile)

        val node = parse(config).documentElement

        assertEquals(
            "com.ubercab.driver,com.didiglobal.driver",
            node.getAttribute("android:packageNames"),
        )
        assertEquals("true", node.getAttribute("android:canRetrieveWindowContent"))
        assertEquals(
            "typeWindowStateChanged|typeWindowContentChanged",
            node.getAttribute("android:accessibilityEventTypes"),
        )
        assertFalse(
            "the reader must not be able to act on the driver app",
            node.getAttribute("android:canPerformGestures").contains("true"),
        )
        assertFalse(
            "the reader must not take over the whole screen",
            node.getAttribute("android:canRequestTouchExplorationMode").contains("true"),
        )
    }

    private fun parse(file: File) = DocumentBuilderFactory.newInstance()
        .apply { isNamespaceAware = false }
        .newDocumentBuilder()
        .parse(file)

    private fun children(root: Element, tag: String): List<Element> =
        (0 until root.childNodes.length)
            .map { root.childNodes.item(it) }
            .filterIsInstance<Element>()
            .filter { it.tagName == tag }
}
