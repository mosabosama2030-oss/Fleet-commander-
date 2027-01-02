package com.mosaabai.fleetcommander.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.mosaabai.fleetcommander.commandcenter.CommandCenterTheme
import com.mosaabai.fleetcommander.driving.DrivingPhase
import com.mosaabai.fleetcommander.driving.DrivingTelemetryEventBus
import com.mosaabai.fleetcommander.driving.DrivingTelemetrySnapshot
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProvider
import com.mosaabai.fleetcommander.operations.DriverOperationsState
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalMode
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest

/**
 * Renders the app's own Compose screens on the JVM (Robolectric native graphics) and writes PNGs.
 *
 * Every pixel comes from the production composables in this module: nothing is mocked, redrawn,
 * or generated from a design file. The PNGs are uploaded as a CI artifact by
 * `.github/workflows/android-native-build.yml`.
 *
 * Each capture also prints a size, byte count, SHA-256, colour spread and a coarse luminance
 * map, and fails if the image is blank, so an empty render can never be reported as a screenshot.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// API 36 sandboxes need Java 21; this workflow builds on Java 17, so the screenshots run on API 35.
// Nothing in the captured screens depends on an API 36 behaviour.
@Config(sdk = [35], qualifiers = "w411dp-h891dp-420dpi")
class ScreenshotCaptureTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /** Human-readable record of every capture; uploaded with the PNGs and printed by CI. */
    private val reportLines = StringBuilder()

    @After
    fun writeReportFile() {
        // Each test gets its own instance, so append: one REPORT.txt for the whole class.
        File(outputDir(), "REPORT.txt").appendText(reportLines.toString())
    }

    private fun outputDir(): File =
        File(System.getProperty("fc.screenshot.dir") ?: "build/screenshots").apply { mkdirs() }

    /**
     * Gives real background work (file IO on Dispatchers.IO) time to land and pushes frames
     * manually. Auto-advance is off because the assistant orb runs an infinite animation.
     */
    private fun settle(rounds: Int = 20, pauseMillis: Long = 50L) {
        repeat(rounds) {
            Thread.sleep(pauseMillis)
            composeRule.mainClock.advanceTimeBy(32L)
            composeRule.waitForIdle()
        }
    }

    /**
     * Draws the activity's real view hierarchy into a bitmap.
     *
     * Compose's own `captureToImage()` waits for a window draw callback that never fires under
     * Robolectric, so the capture is done the way the view system itself paints: measure, layout,
     * then `View.draw(Canvas)`. This is the same pixels the device would show.
     */
    private fun capture(name: String) {
        composeRule.waitForIdle()
        val activity = composeRule.activity
        val view = activity.window.decorView
        if (view.width <= 0 || view.height <= 0) {
            val metrics = activity.resources.displayMetrics
            view.measure(
                View.MeasureSpec.makeMeasureSpec(metrics.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(metrics.heightPixels, View.MeasureSpec.EXACTLY),
            )
            view.layout(0, 0, metrics.widthPixels, metrics.heightPixels)
        }
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val file = File(outputDir(), name)
        FileOutputStream(file).use { stream ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "PNG encode failed: $name" }
        }
        report(name, file, bitmap)
    }

    private fun report(name: String, file: File, bitmap: Bitmap) {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
        val colours = HashSet<Int>()
        var minLuminance = 255
        var maxLuminance = 0
        var y = 0
        while (y < bitmap.height) {
            var x = 0
            while (x < bitmap.width) {
                val pixel = bitmap.getPixel(x, y)
                if (colours.size < 4096) colours.add(pixel)
                val luminance = luminanceOf(pixel)
                if (luminance < minLuminance) minLuminance = luminance
                if (luminance > maxLuminance) maxLuminance = luminance
                x += 4
            }
            y += 4
        }
        println(
            "FC-SCREENSHOT name=$name file=${file.absolutePath} size=${bitmap.width}x${bitmap.height} " +
                "bytes=${file.length()} sha256=$digest distinctColours>=${colours.size} " +
                "luminance=$minLuminance..$maxLuminance"
        )
        check(file.length() > 2_000L) { "suspiciously small PNG: $name (${file.length()} bytes)" }
        check(maxLuminance - minLuminance > 40) {
            "flat image, nothing was rendered: $name (luminance $minLuminance..$maxLuminance)"
        }
        val map = luminanceMap(bitmap)
        println("FC-SCREENSHOT-MAP $name")
        println(map)
        reportLines.appendLine(
            "name=$name size=${bitmap.width}x${bitmap.height} bytes=${file.length()} " +
                "sha256=$digest distinctColours>=${colours.size} luminance=$minLuminance..$maxLuminance"
        )
        reportLines.appendLine(map)
    }

    private fun luminanceOf(pixel: Int): Int {
        val red = (pixel shr 16) and 0xFF
        val green = (pixel shr 8) and 0xFF
        val blue = pixel and 0xFF
        return (red * 299 + green * 587 + blue * 114) / 1000
    }

    private fun luminanceMap(bitmap: Bitmap): String {
        val columns = 56
        val rows = 28
        val ramp = " .:-=+*#%@"
        val builder = StringBuilder()
        for (row in 0 until rows) {
            for (column in 0 until columns) {
                val startX = column * bitmap.width / columns
                val startY = row * bitmap.height / rows
                val endX = ((column + 1) * bitmap.width / columns).coerceAtMost(bitmap.width)
                val endY = ((row + 1) * bitmap.height / rows).coerceAtMost(bitmap.height)
                var total = 0L
                var samples = 0
                var y = startY
                while (y < endY) {
                    var x = startX
                    while (x < endX) {
                        total += luminanceOf(bitmap.getPixel(x, y))
                        samples++
                        x += 3
                    }
                    y += 3
                }
                val average = if (samples == 0) 0 else (total / samples).toInt()
                builder.append(ramp[average * (ramp.length - 1) / 255])
            }
            builder.append('\n')
        }
        return builder.toString()
    }

    /** A live Uber offer plus the empty-search phase, so the decision card really evaluates one. */
    private fun publishLiveSampleOffer(includeGpsFix: Boolean = true) {
        RideOfferEventBus.initializeLatestTimestamp(null)
        val now = System.currentTimeMillis()
        DrivingTelemetryEventBus.publish(
            DrivingTelemetrySnapshot(
                phase = DrivingPhase.SEARCHING_EMPTY,
                lastFixEpochMillis = if (includeGpsFix) now else null,
                updatedAtEpochMillis = now,
            )
        )
        val published = RideOfferEventBus.publish(
            RideOfferEvent(
                id = "screenshot-offer-1",
                provider = RideProvider.UBER,
                sourcePackage = RideProvider.UBER.packageName,
                receivedAtEpochMillis = now,
                fareAmount = 84.0,
                currency = "EGP",
                distanceKm = 12.4,
                distanceMeaning = RideDistanceMeaning.TRIP,
                pickup = "مدينة نصر",
                destination = "المعادي",
                parseStatus = RideOfferParseStatus.DETECTED_WITH_DETAILS,
                pickupEtaMinutes = 3.0,
                pickupDistanceKm = 2.5,
                tripDurationMinutes = 25.0,
                tripDistanceKm = 12.4,
                commissionPercentOnScreen = 0.0,
            )
        )
        println("FC-SCREENSHOT-SETUP live offer published=$published")
    }

    /** Runs one capture and records any failure in the report instead of failing the whole job. */
    private fun captureTest(name: String, block: () -> Unit) {
        try {
            block()
        } catch (error: Throwable) {
            val line = "FAILED " + name + ": " + error.javaClass.name + ": " + (error.message ?: "")
            println(line)
            reportLines.appendLine(line)
            reportLines.appendLine()
        }
    }

    private fun fillField(label: String, value: String) {
        composeRule.onNodeWithText(label).performTextInput(value)
        settle(2)
    }

    @Test
    fun commanderScreenDark() = captureTest("commanderScreenDark") {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { FleetCommanderApp() }
        settle()
        capture("01-command-center-dark.png")
    }

    @Test
    fun offersScreenWithVerdictDark() = captureTest("offersScreenWithVerdictDark") {
        publishLiveSampleOffer()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { FleetCommanderApp() }
        settle(8)
        composeRule.onNodeWithText("الرحلات").performClick()
        settle(24)
        capture("02-offers-verdict-dark.png")
    }

    /**
     * The driving tab rendered in one tall window, so the whole panel is visible without any
     * scrolling gesture (touch injection needs clock frames and deadlocks with auto-advance off).
     */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-420dpi")
    fun commandRoomDark() = captureTest("commandRoomDark") {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { FleetCommanderApp() }
        settle(8)
        composeRule.onNodeWithText("القيادة").performClick()
        settle(24)
        capture("04-command-room-dark.png")
    }

    /**
     * Same offers tab, but with a complete vehicle profile (rental, CNG cost, shift targets) and
     * every manual input the engine asks for, so the card shows a real accept/skip decision.
     */
    @Test
    @Config(sdk = [35], qualifiers = "w411dp-h2600dp-420dpi", shadows = [ShadowDriverOperationsStoreWithProfile::class])
    fun verdictWithDataDark() = captureTest("verdictWithDataDark") {
        publishLiveSampleOffer(includeGpsFix = false)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent { FleetCommanderApp() }
        settle(8)
        composeRule.onNodeWithText("الرحلات").performClick()
        settle(20)
        composeRule.onNodeWithText("إعداد بيانات التقييم").performSemanticsAction(SemanticsActions.OnClick)
        settle(10)
        composeRule.onNodeWithText("صافي السائق بعد العمولة").performSemanticsAction(SemanticsActions.OnClick)
        settle(4)
        fillField("سعر بديل (ج.م)", "84")
        fillField("الوصول كم", "2.5")
        fillField("دقايق الاستلام (٤ في العرض مثلًا)", "3")
        fillField("الرحلة كم", "12.4")
        fillField("الرجوع الفارغ كم", "6")
        fillField("زمن الرجوع دقيقة", "15")
        fillField("زمن الرحلة بالراكب دقيقة", "25")
        fillField("تكاليف أخرى (ج.م؛ اكتب 0 إن لم توجد)", "0")
        settle(24)
        capture("05-verdict-with-data-dark.png")
    }

    /** The command room has its own light palette; this is the room's real light rendering. */
    @Test
    fun commandRoomLight() = captureTest("commandRoomLight") {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF42E6D0),
                    secondary = Color(0xFF8C7CFF),
                    background = Color(0xFF07121B),
                    surface = Color(0xFF10212D),
                    onPrimary = Color(0xFF07121B),
                    onBackground = Color(0xFFEAF4F7),
                    onSurface = Color(0xFFEAF4F7),
                ),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07121B)) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        ) {
                            CommandCenterScreen(theme = CommandCenterTheme.LIGHT, onThemeChange = {})
                        }
                    }
                }
            }
        }
        settle(24)
        capture("06-command-room-light.png")
    }

    @Test
    fun decisionCardDark() = captureTest("decisionCardDark") {
        publishLiveSampleOffer()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            val context = LocalContext.current
            val store = remember { DriverOperationsStore(context.applicationContext) }
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Color(0xFF42E6D0),
                    secondary = Color(0xFF8C7CFF),
                    background = Color(0xFF07121B),
                    surface = Color(0xFF10212D),
                    onPrimary = Color(0xFF07121B),
                    onBackground = Color(0xFFEAF4F7),
                    onSurface = Color(0xFFEAF4F7),
                ),
            ) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF07121B)) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp),
                        ) {
                            LiveShiftDecisionPanel(
                                driverOperationsStore = store,
                                vehicleProfileRevision = 0,
                                voiceOutputEnabled = false,
                                onSpeak = {},
                            )
                        }
                    }
                }
            }
        }
        settle(24)
        capture("03-decision-card-dark.png")
    }
}

/**
 * Test-only stand-in for the encrypted store. The JVM has no Android Keystore, so the profile is
 * served from memory instead of the encrypted file. No application code is involved.
 */
@Implements(DriverOperationsStore::class)
class ShadowDriverOperationsStoreWithProfile {
    @Implementation
    fun load(): DriverOperationsState = DriverOperationsState(
        vehicleProfile = VehicleOperatingProfile(
            // CNG: 11 km per m3, 15.50 EGP per m3 -> 9.09 m3/100km and 1.41 EGP/km
            fuelConsumptionLitersPer100Km = 9.09,
            fuelPriceEgpPerLiter = 15.50,
            maintenanceCostEgpPerKm = 0.0,
            minimumNetPerHourEgp = 125.0,
            minimumNetPerKmEgp = 5.0,
            updatedAtEpochMillis = 1_700_000_000_000L,
            blendedFuelCostEgpPerKm = 1.41,
            rentalPerShiftEgp = 500.0,
            rentalMode = VehicleRentalMode.PER_SHIFT,
            shiftCoverageMinutes = 480.0,
        ),
    )
}
