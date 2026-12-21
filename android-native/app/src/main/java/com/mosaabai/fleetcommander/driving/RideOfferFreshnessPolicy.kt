package com.mosaabai.fleetcommander.driving

import com.mosaabai.fleetcommander.notifications.RideOfferEvent

enum class RideOfferFreshnessStatus { FRESH, STALE, INVALID }

data class RideOfferFreshness(
    val status: RideOfferFreshnessStatus,
    val ageMillis: Long?,
    val reasonArabic: String,
)

/** A notification is actionable only while recent and from its declared provider. */
object RideOfferFreshnessPolicy {
    const val DEFAULT_MAX_AGE_MILLIS = 90_000L

    fun evaluate(
        event: RideOfferEvent?,
        nowEpochMillis: Long,
        maximumAgeMillis: Long = DEFAULT_MAX_AGE_MILLIS,
    ): RideOfferFreshness {
        if (event == null) return RideOfferFreshness(
            RideOfferFreshnessStatus.STALE, null, "لا يوجد عرض حي حديث.",
        )
        if (nowEpochMillis <= 0L || maximumAgeMillis <= 0L ||
            event.receivedAtEpochMillis <= 0L || event.id.isBlank() ||
            event.sourcePackage != event.provider.packageName ||
            nowEpochMillis < event.receivedAtEpochMillis
        ) return RideOfferFreshness(
            RideOfferFreshnessStatus.INVALID, null,
            "توقيت العرض أو مصدر الإشعار غير صالح؛ تم إيقاف استخدامه في القرار.",
        )

        val age = nowEpochMillis - event.receivedAtEpochMillis
        return if (age <= maximumAgeMillis) RideOfferFreshness(
            RideOfferFreshnessStatus.FRESH, age, "العرض حديث من إشعار تطبيق السائق.",
        ) else RideOfferFreshness(
            RideOfferFreshnessStatus.STALE, age, "انتهت صلاحية العرض الحي؛ لن أعتمد على إشعار قديم.",
        )
    }
}
