package com.mosaabai.fleetcommander.notifications

/** Every switch the reader needs, as the driver sees it on the phone. */
data class OfferReaderInputs(
    val accessibilityEnabled: Boolean,
    val notificationAccessEnabled: Boolean,
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
    val serviceRunning: Boolean,
    val vehicleProfileReady: Boolean,
)

enum class OfferReaderBlocker {
    ACCESSIBILITY,
    NOTIFICATION_ACCESS,
    OVERLAY,
    NOTIFICATIONS,
    SERVICE,
    VEHICLE_PROFILE,
}

data class OfferReaderReadiness(
    val ready: Boolean,
    val blockers: List<OfferReaderBlocker>,
    val headlineArabic: String,
    val detailLinesArabic: List<String>,
    val diagnosticLine: String,
)

/**
 * Turns the six switches into one plain answer in Arabic.
 *
 * Silence is what made the driver think the app did nothing, so every missing
 * piece gets its own line and the reason is stated, never implied.
 */
object OfferReaderReadinessPolicy {

    const val DIAGNOSTIC_TAG = "FC-OFFER-READER"

    fun evaluate(inputs: OfferReaderInputs): OfferReaderReadiness {
        val blockers = buildList {
            if (!inputs.accessibilityEnabled) add(OfferReaderBlocker.ACCESSIBILITY)
            if (!inputs.notificationAccessEnabled) add(OfferReaderBlocker.NOTIFICATION_ACCESS)
            if (!inputs.overlayGranted) add(OfferReaderBlocker.OVERLAY)
            if (!inputs.notificationsGranted) add(OfferReaderBlocker.NOTIFICATIONS)
            if (!inputs.serviceRunning) add(OfferReaderBlocker.SERVICE)
            if (!inputs.vehicleProfileReady) add(OfferReaderBlocker.VEHICLE_PROFILE)
        }
        val details = blockers.map(::message)
        val headline = if (blockers.isEmpty()) {
            "قارئ العروض شغال — أول عرض يظهر هتلاقي حكمه على الشاشة"
        } else {
            "قارئ العروض مش شغال — ${details.size} حاجة ناقصة"
        }
        return OfferReaderReadiness(
            ready = blockers.isEmpty(),
            blockers = blockers,
            headlineArabic = headline,
            detailLinesArabic = details,
            diagnosticLine = buildString {
                append(DIAGNOSTIC_TAG)
                append(" a11y=").append(inputs.accessibilityEnabled)
                append(" notifAccess=").append(inputs.notificationAccessEnabled)
                append(" overlay=").append(inputs.overlayGranted)
                append(" notif=").append(inputs.notificationsGranted)
                append(" service=").append(inputs.serviceRunning)
                append(" profile=").append(inputs.vehicleProfileReady)
                append(" blockers=").append(blockers.joinToString(",").ifBlank { "none" })
            },
        )
    }

    fun message(blocker: OfferReaderBlocker): String = when (blocker) {
        OfferReaderBlocker.ACCESSIBILITY ->
            "خدمة قراءة الشاشة مش مفعّلة — من غيرها مفيش عرض بيتقرا أصلًا. افتح إعدادات إمكانية الوصول وفعّل «Fleet Commander»."
        OfferReaderBlocker.NOTIFICATION_ACCESS ->
            "الوصول للإشعارات مش مفعّل — إشعارات أوبر/ديدي مش هتوصلنا. افتح إعدادات الوصول للإشعارات وفعّل «Fleet Commander»."
        OfferReaderBlocker.OVERLAY ->
            "صلاحية «الرسم فوق التطبيقات» مش ممنوحة — الحكم مش هيظهر فوق شاشة أوبر/ديدي. امنحها من الإعدادات."
        OfferReaderBlocker.NOTIFICATIONS ->
            "إشعارات التطبيق مرفوضة — الخدمة مش هتقدر تفضل شغالة في الخلفية. اسمح بالإشعارات."
        OfferReaderBlocker.SERVICE ->
            "خدمة الحكم واقفة — اضغط «شغّل قارئ العروض» تحت."
        OfferReaderBlocker.VEHICLE_PROFILE ->
            "ملف السيارة ناقص (تكلفة الكيلومتر أو هدف الساعة) — الحكم هيطلع «مش متأكد». ظبّطه من «ملف السيارة»."
    }
}
