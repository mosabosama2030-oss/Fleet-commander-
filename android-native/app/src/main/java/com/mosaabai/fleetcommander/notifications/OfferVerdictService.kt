package com.mosaabai.fleetcommander.notifications

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.mosaabai.fleetcommander.MainActivity
import com.mosaabai.fleetcommander.core.ShiftSessionPolicy
import com.mosaabai.fleetcommander.data.LocalConversationRepository
import com.mosaabai.fleetcommander.driving.DrivingTelemetryStore
import com.mosaabai.fleetcommander.driving.ShiftDistanceBudgetPolicy
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.shift.LiveOfferVerdictEngine
import com.mosaabai.fleetcommander.shift.LiveVerdictContext
import com.mosaabai.fleetcommander.shift.LiveVerdictContextBuilder
import com.mosaabai.fleetcommander.shift.OfferVerdictCard
import com.mosaabai.fleetcommander.shift.OfferVerdictFormatter
import com.mosaabai.fleetcommander.shift.OfferVerdictInputsFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Turns every parsed offer into a verdict with no driver input.
 *
 * It reads the same stores the app's own screens read: the vehicle profile, the
 * GPS shift budget and the shift sessions. Nothing here types a number, taps
 * another app, or performs a ride action.
 */
class OfferVerdictService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private lateinit var overlay: OfferVerdictOverlay
    private var lastPriceLessCardAtMillis: Long? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        overlay = OfferVerdictOverlay(applicationContext)
        createNotificationChannel()
        observeOffers()
        logReadiness("service-on-create")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "service-stop requested")
            isRunning = false
            OfferVerdictBus.clear()
            overlay.hide()
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        logReadiness("service-started")
        val notification = buildNotification()
        // The special-use type exists from Android 14; older releases take the plain form.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "service-destroyed")
        serviceScope.cancel()
        runCatching { overlay.hide() }
        super.onDestroy()
    }

    /**
     * One line per start, in the app's own log, so the chain from the button to a
     * drawn verdict can be proven on the phone instead of guessed at.
     */
    private fun logReadiness(reason: String) {
        val readiness = runCatching {
            OfferReaderReadinessPolicy.evaluate(OfferReaderStatus.snapshot(this))
        }.getOrNull() ?: return
        Log.i(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "$reason ${readiness.diagnosticLine}")
        if (!readiness.ready) {
            readiness.detailLinesArabic.forEach {
                Log.w(OfferReaderReadinessPolicy.DIAGNOSTIC_TAG, "$reason missing: $it")
            }
        }
    }

    private fun observeOffers() {
        serviceScope.launch {
            RideOfferEventBus.events.collectLatest { event ->
                val card = try {
                    verdictFor(event)
                } catch (_: Exception) {
                    // No verdict for this offer; the card already on screen stays as it is.
                    return@collectLatest
                }
                if (card == null) {
                    OfferVerdictBus.clear(event.id)
                    withContext(Dispatchers.Main) { overlay.hide() }
                    return@collectLatest
                }
                val priceLess = event.fareAmount == null
                val now = System.currentTimeMillis()
                if (!NotificationCardThrottle.shouldShow(now, lastPriceLessCardAtMillis, priceLess)) {
                    // A price-less card inside the window is held back; the offer is still
                    // in the inbox, and the next real card replaces this one.
                    return@collectLatest
                }
                lastPriceLessCardAtMillis = if (priceLess) now else null
                OfferVerdictBus.publish(card)
                withContext(Dispatchers.Main) {
                    if (overlay.canDraw()) overlay.show(card) else overlay.hide()
                }
            }
        }
    }

    /**
     * A notification offer is judged by the notification path, which states where the
     * verdict came from and never fills a gap; a screen offer keeps the full-data
     * verdict. A notification that is no longer an offer gets no card at all.
     */
    private fun verdictFor(event: RideOfferEvent): OfferVerdictCard? {
        val now = System.currentTimeMillis()
        val context = liveContext(event, now)
        return when (val outcome = NotificationOfferFallback.evaluate(event, context, now)) {
            NotificationVerdictOutcome.NotFromNotification ->
                OfferVerdictFormatter.format(LiveOfferVerdictEngine.evaluate(event, context), offerId = event.id)
            NotificationVerdictOutcome.Expired -> null
            is NotificationVerdictOutcome.Verdict -> outcome.verdict.card
        }
    }

    private fun liveContext(event: RideOfferEvent, now: Long): LiveVerdictContext {
        val profile = DriverOperationsStore(applicationContext).load().vehicleProfile
        val telemetry = DrivingTelemetryStore(applicationContext).load()
        val budget = telemetry.shiftBudget

        val elapsedMinutes = activeShiftElapsedMinutes(now)
        val distanceBudget = ShiftDistanceBudgetPolicy.evaluate(
            maximumShiftKilometers = budget.maximumShiftKilometers,
            distanceBeforeTrackingKm = budget.distanceBeforeTrackingKm,
            observedDistanceKm = telemetry.accumulatedDistanceKm,
            unobservedGapCount = telemetry.unobservedGapCount,
            gpsGapDistanceCorrectionKm = budget.gpsGapDistanceCorrectionKm,
        )

        val inputs = OfferVerdictInputsFactory.build(
            targetNetEgp = budget.targetNetEgp,
            actualNetEgp = budget.actualNetOverrideEgp,
            plannedMinutes = budget.plannedMinutes,
            elapsedMinutes = elapsedMinutes,
            maximumShiftKilometers = budget.maximumShiftKilometers,
            accountedKilometers = distanceBudget.accountedDistanceKm,
            rentPerShiftEgp = profile?.selectedRentalAmountEgp(),
            blendedFuelCostEgpPerKm = profile?.blendedFuelCostEgpPerKm,
            fuelConsumptionLitersPer100Km = profile?.fuelConsumptionLitersPer100Km,
            fuelPriceEgpPerLiter = profile?.fuelPriceEgpPerLiter,
            maintenanceCostEgpPerKm = profile?.maintenanceCostEgpPerKm,
            targetNetPerKmEgp = profile?.minimumNetPerKmEgp,
            targetNetPerHourEgp = profile?.minimumNetPerHourEgp,
            minuteOfDay = minuteOfDay(now),
            serviceClass = OfferVerdictInputsFactory.serviceClassOf(event.system),
            tripsDoneInShift = null,
        )

        return LiveVerdictContextBuilder.build(inputs)
    }

    private fun activeShiftElapsedMinutes(nowEpochMillis: Long): Double? {
        val state = runCatching { LocalConversationRepository(applicationContext).loadState() }.getOrNull()
        val active = state?.shiftSessions?.lastOrNull { it.endedAtEpochMillis == null } ?: return null
        val elapsedMillis = ShiftSessionPolicy.activeElapsedMillis(active, nowEpochMillis)
        return elapsedMillis / 60_000.0
    }

    private fun minuteOfDay(nowEpochMillis: Long): Int {
        val calendar = Calendar.getInstance().apply { timeInMillis = nowEpochMillis }
        return calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "قرار العروض الفوري",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "حكم خد/سيب على عرض الرحلة لحظة ظهوره"
                },
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("قارئ العروض شغال")
            .setContentText("بيقرا عرض الرحلة ويطلع الحكم من غير ما تكتب حاجة")
            .setSmallIcon(android.R.drawable.ic_menu_directions)
            .setContentIntent(openApp)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "fleet_commander_offer_verdict"
        private const val NOTIFICATION_ID = 4201
        private const val OPEN_REQUEST_CODE = 4202
        const val ACTION_STOP = "com.mosaabai.fleetcommander.action.STOP_OFFER_VERDICT"

        /** True while the foreground service is alive; the launcher card reads it. */
        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, OfferVerdictService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, OfferVerdictService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
