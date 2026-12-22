package com.mosaabai.fleetcommander.operations

import java.util.Locale

/**
 * Deterministic, aggregate-only facts from the captain's own manually logged rides.
 *
 * Windows are rolling (the last 24 hours / 7 days before "now"), never calendar days, so the
 * result does not depend on a time zone and an assistant cannot mistake it for "today".
 * Only completed rides count toward money figures. A ride without every actual cost is counted
 * as "completed" but not as "with net": its missing costs are never treated as zero.
 * No record ID, offer ID, zone or timestamp is exposed.
 */
data class RideHistoryWindow(
    val label: String,
    val completedCount: Int,
    /** Completed rides whose payout and all three actual costs were entered. */
    val completedWithNetCount: Int,
    val netTotalEgp: Double?,
    val distanceKm: Double?,
    /** Net per hour over rides that have BOTH a net and a duration; null if there are none. */
    val netPerHourEgp: Double?,
    val netPerHourRideCount: Int,
)

object RideHistoryFacts {
    const val DAY_MILLIS = 86_400_000L
    const val WEEK_MILLIS = 7L * DAY_MILLIS

    /** Window of records with `now - lengthMillis < recordedAt <= now`; `null` length means all records up to now. */
    fun window(
        label: String,
        records: List<RideHistoryRecord>,
        nowEpochMillis: Long,
        lengthMillis: Long?,
    ): RideHistoryWindow {
        require(nowEpochMillis >= 0L) { "Current time cannot be negative" }
        require(lengthMillis == null || lengthMillis > 0L) { "Window length must be positive" }
        val completed = records.filter {
            it.status == RideLogStatus.COMPLETED &&
                it.recordedAtEpochMillis <= nowEpochMillis &&
                (lengthMillis == null || it.recordedAtEpochMillis > nowEpochMillis - lengthMillis)
        }
        val withNet = completed.mapNotNull { record -> record.actualNetEgpOrNull()?.let { record to it } }
        val netTotal = withNet.sumOf { it.second }.takeIf { withNet.isNotEmpty() && it.isFinite() }
        val distances = completed.mapNotNull { it.actualTotalDistanceKm }
        val timed = withNet.filter { (record, _) -> (record.actualDurationMinutes ?: 0.0) > 0.0 }
        val timedNet = timed.sumOf { it.second }
        val timedMinutes = timed.sumOf { it.first.actualDurationMinutes ?: 0.0 }
        val perHour = if (timed.isNotEmpty() && timedMinutes > 0.0) {
            (timedNet / (timedMinutes / 60.0)).takeIf { it.isFinite() }
        } else {
            null
        }
        return RideHistoryWindow(
            label = label,
            completedCount = completed.size,
            completedWithNetCount = withNet.size,
            netTotalEgp = netTotal,
            distanceKm = distances.sum().takeIf { distances.isNotEmpty() && it.isFinite() },
            netPerHourEgp = perHour,
            netPerHourRideCount = timed.size,
        )
    }

    fun windows(records: List<RideHistoryRecord>, nowEpochMillis: Long): List<RideHistoryWindow> = listOf(
        window("آخر 24 ساعة (نافذة متحركة وليست يومًا تقويميًا)", records, nowEpochMillis, DAY_MILLIS),
        window("آخر 7 أيام (نافذة متحركة)", records, nowEpochMillis, WEEK_MILLIS),
        window("كل السجل المحفوظ", records, nowEpochMillis, null),
    )

    /** One line per window that has at least one completed ride; empty when nothing completed. */
    fun describe(windows: List<RideHistoryWindow>): List<String> =
        windows.filter { it.completedCount > 0 }.map(::describe)

    fun describe(window: RideHistoryWindow): String {
        val parts = mutableListOf("${window.completedCount} رحلة مكتملة")
        if (window.netTotalEgp != null) {
            val missing = window.completedCount - window.completedWithNetCount
            val note = if (missing > 0) " (من ${window.completedWithNetCount} رحلة مكتملة التكاليف فقط)" else ""
            parts += "صافي فعلي ${money(window.netTotalEgp)} جنيه$note"
        } else {
            parts += "الصافي غير محسوب لأن تكاليف هذه الرحلات لم تُدخل كاملة"
        }
        window.netPerHourEgp?.let {
            parts += "متوسط الصافي ${money(it)} جنيه/ساعة (على ${window.netPerHourRideCount} رحلة لها مدة)"
        }
        window.distanceKm?.let { parts += "مسافة مسجلة ${oneDecimal(it)} كم" }
        return "${window.label}: ${parts.joinToString("؛ ")}."
    }

    private fun money(value: Double): String = String.format(Locale.US, "%.2f", value)

    private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)
}
