package com.mosaabai.fleetcommander.driving

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.util.Log
import com.mosaabai.fleetcommander.MainActivity
import com.mosaabai.fleetcommander.operations.DriverOperationsStore
import com.mosaabai.fleetcommander.operations.RentalPeriodStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * User-started location foreground service.
 * It stores encrypted aggregates only; raw coordinates remain in the in-memory accumulator.
 */
class LocationForegroundService : Service() {
    private lateinit var locationManager: LocationManager
    private lateinit var store: DrivingTelemetryStore
    private lateinit var operationsStore: DriverOperationsStore
    private lateinit var accumulator: LocationAccumulator
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var isRequestingUpdates = false
    private var locationThread: HandlerThread? = null
    private var lastPersistedAtEpochMillis = 0L
    private var lastPersistedDistanceMeters = 0.0
    private var suppressFinalPersistence = false

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            val result = accumulator.accept(
                LocationPoint(
                    latitude = location.latitude,
                    longitude = location.longitude,
                    accuracyMeters = location.accuracy.toDouble(),
                    speedMetersPerSecond = if (location.hasSpeed()) location.speed.toDouble() else null,
                    timestampEpochMillis = location.time
                )
            )
            val snapshot = result.snapshot
            DrivingTelemetryEventBus.publish(snapshot)

            val now = System.currentTimeMillis()
            val distanceDelta = snapshot.accumulatedDistanceMeters - lastPersistedDistanceMeters
            if (result.disposition == LocationFixDisposition.ACCEPTED_AFTER_GAP ||
                now - lastPersistedAtEpochMillis >= PERSIST_INTERVAL_MILLIS ||
                distanceDelta >= PERSIST_DISTANCE_METERS
            ) {
                persistSnapshot(snapshot)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        store = DrivingTelemetryStore(applicationContext)
        operationsStore = DriverOperationsStore(applicationContext)
        DrivingTelemetryEventBus.registerPhaseChangeListener { _, published ->
            if (::accumulator.isInitialized) {
                val previous = accumulator.snapshot
                val updated = accumulator.setPhase(
                    published.phase,
                    published.phaseStartedAtEpochMillis ?: published.updatedAtEpochMillis,
                )
                if (previous.phase != updated.phase) {
                    serviceScope.launch {
                        recordRentalPhase(previous, updated.phaseStartedAtEpochMillis ?: updated.updatedAtEpochMillis)
                        persistSnapshot(accumulator.snapshot)
                    }
                } else if (
                    previous.phaseStartedAtEpochMillis != updated.phaseStartedAtEpochMillis ||
                    previous.phaseStartGapCountAtStart != updated.phaseStartGapCountAtStart
                ) {
                    // A legacy phase or a phase resumed after a GPS gap gets a new
                    // explicit billing baseline; the uncertain interval is not charged.
                    serviceScope.launch { persistSnapshot(updated) }
                }
            }
        }
        DrivingTelemetryEventBus.registerShiftBudgetChangeListener { budget ->
            if (::accumulator.isInitialized) accumulator.setShiftBudget(budget)
        }
        DrivingTelemetryEventBus.registerZoneResolutionChangeListener { resolution ->
            if (::accumulator.isInitialized) {
                DrivingTelemetryEventBus.publish(accumulator.setZoneResolution(resolution))
            }
        }
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!::store.isInitialized || !::locationManager.isInitialized) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_CLEAR_AND_STOP) {
            suppressFinalPersistence = true
            stopTracking(persist = false)
            val requestId = intent.getStringExtra(EXTRA_CLEAR_REQUEST_ID).orEmpty()
            val cleared = runCatching { store.clear() }.isSuccess
            if (cleared) DrivingTelemetryEventBus.publish(DrivingTelemetrySnapshot())
            DrivingTelemetryEventBus.publishClearAcknowledgement(requestId, cleared)
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_STOP) {
            if (::accumulator.isInitialized) {
                val previous = accumulator.snapshot
                val now = System.currentTimeMillis()
                val stopped = accumulator.setPhase(DrivingPhase.UNKNOWN, now).copy(
                    speedKmh = null,
                    updatedAtEpochMillis = now,
                )
                stopTracking(persist = false)
                serviceScope.launch {
                    recordRentalPhase(previous, now)
                    persistSnapshot(stopped)
                    withContext(Dispatchers.Main) {
                        stopForeground(true)
                        stopSelf(startId)
                    }
                }
            } else {
                stopTracking(persist = false)
                stopForeground(true)
                stopSelf(startId)
            }
            return START_NOT_STICKY
        }
        // Fail closed: only the explicit user-facing START command may begin GPS.
        if (intent?.action != ACTION_START) {
            // Ignore unknown commands without terminating a valid active tracking session.
            if (!isRequestingUpdates) stopSelf(startId)
            return START_NOT_STICKY
        }

        try {
            // Revalidate permissions at the service boundary. UI checks are not a
            // security boundary: another in-app caller or a permission change between
            // the UI check and service start must not begin location tracking.
            val permissionBlockReason = LocationTrackingPermissionPolicy.evaluate(
                apiLevel = Build.VERSION.SDK_INT,
                fineLocationGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED,
                coarseLocationGranted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
                    PackageManager.PERMISSION_GRANTED,
                notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED,
            )
            if (permissionBlockReason != LocationTrackingPermissionBlockReason.ALLOWED) {
                // Preserve any already accumulated telemetry before stopping an active session.
                stopTracking()
                stopForeground(true)
                stopSelf(startId)
                return START_NOT_STICKY
            }

            val requestedShiftId = intent?.getStringExtra(EXTRA_SHIFT_ID)
                ?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("A saved active shift is required before location tracking")
            if (!::accumulator.isInitialized || accumulator.snapshot.shiftId != requestedShiftId) {
                val shiftSnapshot = store.startShift(requestedShiftId)
                accumulator = LocationAccumulator(shiftSnapshot)
                // A phase can be selected before GPS starts or while its service is down.
                // Start automatic rental timing only from this tracking session boundary.
                val trackingSnapshot = accumulator.rebaselineCurrentPhase(System.currentTimeMillis())
                if (trackingSnapshot != shiftSnapshot) store.save(trackingSnapshot)
                lastPersistedAtEpochMillis = trackingSnapshot.updatedAtEpochMillis
                lastPersistedDistanceMeters = trackingSnapshot.accumulatedDistanceMeters
                DrivingTelemetryEventBus.publish(trackingSnapshot)
            }
            val notification = buildNotification()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
            startTracking()
        } catch (_: SecurityException) {
            stopTracking()
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: IllegalStateException) {
            stopTracking()
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        } catch (_: Exception) {
            stopTracking()
            stopForeground(true)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        return START_NOT_STICKY
    }

    private fun startTracking() {
        val fineGranted = checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarseGranted = checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        if (!fineGranted && !coarseGranted) throw SecurityException("Location permission is not granted")

        val provider = when {
            fineGranted && locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ->
                LocationManager.GPS_PROVIDER
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER) ->
                LocationManager.NETWORK_PROVIDER
            fineGranted && locationManager.isProviderEnabled(LocationManager.PASSIVE_PROVIDER) ->
                LocationManager.PASSIVE_PROVIDER
            else -> throw IllegalStateException("No permitted location provider is enabled")
        }

        val callbackThread = HandlerThread("FleetCommanderLocation").apply { start() }
        locationThread = callbackThread
        locationManager.requestLocationUpdates(
            provider,
            LOCATION_INTERVAL_MILLIS,
            MINIMUM_UPDATE_DISTANCE_METERS,
            locationListener,
            callbackThread.looper
        )
        isRequestingUpdates = true
    }

    private fun recordRentalPhase(previous: DrivingTelemetrySnapshot, endedAtEpochMillis: Long) {
        runCatching {
            if (previous.phaseStartGapCountAtStart == null ||
                previous.phaseStartGapCountAtStart != previous.unobservedGapCount
            ) return
            val period = operationsStore.load().rentalPeriods
                .singleOrNull { it.status == RentalPeriodStatus.OPEN }
                ?: return
            val activity = RentalPeriodPhaseRecorder.createActivity(previous, endedAtEpochMillis, period)
                ?: return
            operationsStore.appendRentalActivity(period.id, activity)
        }.onFailure { error ->
            Log.w(TAG, "Rental activity not auto-recorded; reconcile the phase in the rental ledger panel.", error)
        }
    }

    private fun persistSnapshot(snapshot: DrivingTelemetrySnapshot) {
        val stored = runCatching { store.load() }.getOrNull() ?: return
        if (stored.shiftId != snapshot.shiftId) {
            stopTracking(persist = false)
            return
        }
        val merged = snapshot.copy(shiftBudget = stored.shiftBudget)
        runCatching { store.save(merged) }.onSuccess {
            accumulator.setShiftBudget(stored.shiftBudget)
            lastPersistedAtEpochMillis = System.currentTimeMillis()
            lastPersistedDistanceMeters = merged.accumulatedDistanceMeters
        }
    }

    private fun stopTracking(persist: Boolean = true) {
        if (isRequestingUpdates) {
            runCatching { locationManager.removeUpdates(locationListener) }
            isRequestingUpdates = false
        }
        locationThread?.quitSafely()
        locationThread = null
        if (persist && ::accumulator.isInitialized && ::store.isInitialized) {
            val stopped = accumulator.snapshot.copy(
                speedKmh = null,
                updatedAtEpochMillis = System.currentTimeMillis()
            )
            val stored = runCatching { store.load() }.getOrNull()
            if (stored != null && stored.shiftId == stopped.shiftId) {
                val merged = stopped.copy(shiftBudget = stored.shiftBudget)
                runCatching { store.save(merged) }
                DrivingTelemetryEventBus.publish(merged)
            } else {
                DrivingTelemetryEventBus.publish(stopped)
            }
        }
    }

    override fun onDestroy() {
        DrivingTelemetryEventBus.registerPhaseChangeListener(null)
        DrivingTelemetryEventBus.registerShiftBudgetChangeListener(null)
        DrivingTelemetryEventBus.registerZoneResolutionChangeListener(null)
        stopTracking(persist = !suppressFinalPersistence)
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ID,
                    "متابعة حركة السيارة",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "إشعار ظاهر أثناء تتبع مسافة الشيفت"
                }
            )
        }
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            OPEN_REQUEST_CODE,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this,
            STOP_REQUEST_CODE,
            Intent(this, LocationForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setContentTitle("Fleet Commander — تتبع الشيفت")
            .setContentText("قياس المسافة والسرعة محليًا. اضغط إيقاف عند انتهاء التتبع.")
            .setSmallIcon(android.R.drawable.ic_menu_mylocation)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_pause,
                    "إيقاف التتبع",
                    stop
                ).build()
            )
            .build()
    }

    companion object {
        const val ACTION_START = "com.mosaabai.fleetcommander.driving.START_LOCATION_TRACKING"
        const val ACTION_STOP = "com.mosaabai.fleetcommander.driving.STOP_LOCATION_TRACKING"
        const val ACTION_CLEAR_AND_STOP = "com.mosaabai.fleetcommander.driving.CLEAR_AND_STOP_LOCATION_TRACKING"
        const val EXTRA_SHIFT_ID = "com.mosaabai.fleetcommander.driving.EXTRA_SHIFT_ID"
        const val EXTRA_CLEAR_REQUEST_ID = "com.mosaabai.fleetcommander.driving.EXTRA_CLEAR_REQUEST_ID"
        private const val CHANNEL_ID = "fleet_commander_location_tracking"
        private const val TAG = "FleetCommanderRental"
        private const val NOTIFICATION_ID = 4301
        private const val OPEN_REQUEST_CODE = 4302
        private const val STOP_REQUEST_CODE = 4303
        private const val LOCATION_INTERVAL_MILLIS = 5_000L
        private const val MINIMUM_UPDATE_DISTANCE_METERS = 8f
        private const val PERSIST_INTERVAL_MILLIS = 30_000L
        private const val PERSIST_DISTANCE_METERS = 250.0
    }
}
