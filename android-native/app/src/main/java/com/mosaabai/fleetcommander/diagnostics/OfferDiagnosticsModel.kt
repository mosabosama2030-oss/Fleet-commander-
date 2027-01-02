package com.mosaabai.fleetcommander.diagnostics

import com.mosaabai.fleetcommander.notifications.OfferReaderInputs
import com.mosaabai.fleetcommander.notifications.OfferReaderReadinessPolicy
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferParseStatus
import com.mosaabai.fleetcommander.notifications.RideProviderSystem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The diagnostics screen's whole brain, with no Android type in it.
 *
 * It answers one question in the driver's words: why is the reader not working?
 * Every line is a fact that was read from the phone, never an assumption, and a
 * fact the app cannot see is marked unknown instead of being guessed either way.
 */

/** How one line of the report reads at a glance. */
enum class DiagnosticState { OK, MISSING, UNKNOWN }

/** The verdict column's colour: the same three colours the overlay uses. */
enum class DiagnosticTone { GREEN, AMBER, RED, GREY }

data class DiagnosticCheck(
    val id: String,
    val titleArabic: String,
    val state: DiagnosticState,
    val valueArabic: String,
    val detailArabic: String? = null,
    /**
     * False for the one line that reports an outcome rather than a switch: "no
     * event was ever read" is what the missing switch produces, not another
     * thing to fix, so it must not be counted as one more missing piece.
     */
    val countsAsBlocker: Boolean = true,
) {
    val symbol: String
        get() = when (state) {
            DiagnosticState.OK -> "✓"
            DiagnosticState.MISSING -> "✕"
            DiagnosticState.UNKNOWN -> "?"
        }
}

/** The verdict that came out for one stored offer, already worded for the driver. */
data class DiagnosticVerdict(val text: String, val tone: DiagnosticTone)

/**
 * Whether a driver app the reader listens to is on this phone.
 *
 * [NOT_VISIBLE] is its own answer: Android 11+ hides installed apps from a caller
 * that did not declare them in the manifest's queries block, and "cannot see it"
 * is not the same fact as "not installed".
 */
enum class RideAppPresence { INSTALLED, NOT_FOUND, NOT_VISIBLE }

data class RideAppFact(
    val packageName: String,
    val label: String,
    val presence: RideAppPresence,
    val versionName: String? = null,
)

/** One line of the last-20 table: what was read, from where, and what it decided. */
data class DiagnosticOfferRow(
    val atEpochMillis: Long,
    val timeText: String,
    val packageName: String,
    val providerText: String,
    val fareText: String,
    val distanceText: String,
    val verdictText: String,
    val tone: DiagnosticTone,
    val partial: Boolean,
)

data class DiagnosticErrorEntry(
    val atEpochMillis: Long,
    val timeText: String,
    val source: String,
    val message: String,
)

/** Everything the screen managed to read from the phone, handed to the policy. */
data class DiagnosticsInputs(
    val nowEpochMillis: Long,
    val deviceText: String,
    val appText: String,
    val readerInputs: OfferReaderInputs,
    val accessibilityRegistered: Boolean? = null,
    val accessibilityBound: Boolean? = null,
    val rideApps: List<RideAppFact> = emptyList(),
    val offers: List<RideOfferEvent> = emptyList(),
    val liveVerdictLine: String? = null,
    val inboxError: String? = null,
    val lastError: DiagnosticErrorEntry? = null,
    val zone: ZoneId = ZoneId.systemDefault(),
)

/** What the screen draws, and what the copy button puts on the clipboard. */
data class DiagnosticsReport(
    val generatedAtEpochMillis: Long,
    val generatedAtText: String,
    val deviceText: String,
    val appText: String,
    val headlineArabic: String,
    val conclusionArabic: String,
    val checks: List<DiagnosticCheck>,
    val offers: List<DiagnosticOfferRow>,
    val liveVerdictLine: String?,
    val lastError: DiagnosticErrorEntry?,
    val notes: List<String>,
) {
    val missingCount: Int get() = checks.count { it.state == DiagnosticState.MISSING && it.countsAsBlocker }

    /** The whole screen as plain text, ready to paste into a message. */
    fun plainText(): String = buildString {
        append(COPY_MARKER).append(" تقرير تشخيص قارئ العروض — Fleet Commander").append('\n')
        append("الوقت: ").append(generatedAtText).append('\n')
        append("الجهاز: ").append(deviceText).append('\n')
        append("التطبيق: ").append(appText).append('\n')
        append("الحكم العام: ").append(headlineArabic).append('\n')
        append("السبب الأقرب: ").append(conclusionArabic).append('\n')
        append('\n').append("المفاتيح:").append('\n')
        if (checks.isEmpty()) {
            append("مفيش فحوصات متقروءة").append('\n')
        } else {
            checks.forEach { check ->
                append(check.symbol).append(' ').append(check.titleArabic).append(": ").append(check.valueArabic).append('\n')
                check.detailArabic?.let { append("   ").append(it).append('\n') }
            }
        }
        append('\n').append("آخر 20 حدث قراءة (الأحدث الأول):").append('\n')
        if (offers.isEmpty()) {
            append("مفيش حدث قراءة واحد في المخزن").append('\n')
        } else {
            offers.forEachIndexed { index, row ->
                append(index + 1).append(". ").append(row.timeText)
                append(" · ").append(row.packageName)
                append(" · ").append(row.providerText)
                append(" · ").append(row.fareText)
                append(" · ").append(row.distanceText)
                append(" · ").append(row.verdictText)
                if (row.partial) append(" · قراءة ناقصة")
                append('\n')
            }
        }
        append('\n').append("آخر حكم ظهر: ").append(liveVerdictLine ?: "مفيش حكم ظاهر دلوقتي").append('\n')
        append("آخر خطأ: ")
        if (lastError == null) {
            append("مفيش خطأ مسجّل")
        } else {
            append(lastError.timeText).append(" · ").append(lastError.source).append(" · ").append(lastError.message)
        }
        append('\n')
        if (notes.isNotEmpty()) {
            append('\n').append("ملاحظات:").append('\n')
            notes.forEach { append("- ").append(it).append('\n') }
        }
    }

    companion object {
        const val COPY_MARKER = "[FC-DIAG]"
    }
}

/**
 * Turns the six switches plus what the stores hold into one plain answer.
 *
 * The order of the checks is the order of the chain: permission, then service,
 * then profile, then the apps it listens to, then the events themselves. The
 * first missing link is the conclusion, so the driver never has to work it out.
 */
object OfferDiagnosticsPolicy {

    const val MAX_OFFER_ROWS = 20
    const val NO_EVENTS_CONCLUSION =
        "كل المفاتيح مفتوحة ومفيش حدث قراءة واحد. يعني الخدمة مسجّلة بس مش بتستقبل أحداث من تطبيق السواقة: راجع إنك بتشتغل على Uber Driver أو DiDi Captain نفسهم، وإن عرض الرحلة ظهر على الشاشة فعلًا."

    fun build(
        inputs: DiagnosticsInputs,
        verdictOf: (RideOfferEvent) -> DiagnosticVerdict? = { null },
    ): DiagnosticsReport {
        val readiness = OfferReaderReadinessPolicy.evaluate(inputs.readerInputs)
        val checks = buildList {
            add(accessibilityCheck(inputs))
            add(notificationAccessCheck(inputs))
            add(overlayCheck(inputs))
            add(notificationsCheck(inputs))
            add(serviceCheck(inputs))
            add(profileCheck(inputs))
            inputs.rideApps.takeIf { it.isNotEmpty() }?.let { add(rideAppsCheck(it)) }
            add(eventsCheck(inputs))
        }
        val rows = inputs.offers
            .sortedByDescending { it.receivedAtEpochMillis }
            .take(MAX_OFFER_ROWS)
            .map { row(it, inputs.zone, verdictOf(it)) }

        val missing = checks.filter { it.state == DiagnosticState.MISSING && it.countsAsBlocker }
        val unknown = checks.filter { it.state == DiagnosticState.UNKNOWN }

        val headline = when {
            missing.isNotEmpty() -> "قارئ العروض مش شغال — ${missing.size} حاجة ناقصة"
            rows.isEmpty() -> "الصلاحيات مفتوحة ومفيش عرض اتقرأ"
            else -> "قارئ العروض شغال — آخر عرض ${DiagnosticClock.relative(inputs.nowEpochMillis, rows.first().atEpochMillis)}"
        }
        val conclusion = when {
            inputs.inboxError != null ->
                "مش قادر أقرا مخزن العروض: ${inputs.inboxError}"
            missing.isNotEmpty() -> {
                val first = missing.first()
                "أقرب سبب: «${first.titleArabic}» — ${first.detailArabic ?: first.valueArabic}"
            }
            rows.isEmpty() -> NO_EVENTS_CONCLUSION
            !readiness.ready -> "في حاجة ناقصة في السلسلة: ${readiness.detailLinesArabic.joinToString(" | ")}"
            else -> "السلسلة كاملة: ${rows.size} عرض في المخزن، وآخرهم ${DiagnosticClock.relative(inputs.nowEpochMillis, rows.first().atEpochMillis)}."
        }

        return DiagnosticsReport(
            generatedAtEpochMillis = inputs.nowEpochMillis,
            generatedAtText = DiagnosticClock.dateTimeText(inputs.nowEpochMillis, inputs.zone),
            deviceText = inputs.deviceText,
            appText = inputs.appText,
            headlineArabic = headline,
            conclusionArabic = conclusion,
            checks = checks,
            offers = rows,
            liveVerdictLine = inputs.liveVerdictLine,
            lastError = inputs.lastError,
            notes = notes(inputs, unknown.size),
        )
    }

    private fun accessibilityCheck(inputs: DiagnosticsInputs): DiagnosticCheck {
        val enabled = inputs.readerInputs.accessibilityEnabled
        val registered = inputs.accessibilityRegistered
        val bound = inputs.accessibilityBound
        val detail = when {
            !enabled ->
                "مقفولة من إعدادات النظام. من غيرها مفيش عرض بيتقرا أصلًا — افتح إعدادات إمكانية الوصول وفعّل «Fleet Commander»."
            registered == false ->
                "مكتوبة في الإعدادات بس النظام مش شايفها كخدمة مفعّلة — اقفلها وافتحها تاني من إعدادات إمكانية الوصول."
            bound == false ->
                "مفعّلة في الإعدادات بس مش مربوطة بالنظام دلوقتي — اقفلها وافتحها تاني."
            else -> null
        }
        return DiagnosticCheck(
            id = ID_ACCESSIBILITY,
            titleArabic = "خدمة قراءة الشاشة",
            state = when {
                !enabled || registered == false -> DiagnosticState.MISSING
                bound == false -> DiagnosticState.UNKNOWN
                else -> DiagnosticState.OK
            },
            valueArabic = if (enabled) "مفعّلة" else "مقفولة",
            detailArabic = detail,
        )
    }

    private fun notificationAccessCheck(inputs: DiagnosticsInputs): DiagnosticCheck =
        DiagnosticCheck(
            id = ID_NOTIFICATION_ACCESS,
            titleArabic = "الوصول للإشعارات",
            state = if (inputs.readerInputs.notificationAccessEnabled) DiagnosticState.OK else DiagnosticState.MISSING,
            valueArabic = if (inputs.readerInputs.notificationAccessEnabled) "مفعّل" else "مقفول",
            detailArabic = if (inputs.readerInputs.notificationAccessEnabled) {
                null
            } else {
                "إشعارات أوبر/ديدي مش هتوصلنا. افتح إعدادات الوصول للإشعارات وفعّل «Fleet Commander»."
            },
        )

    private fun overlayCheck(inputs: DiagnosticsInputs): DiagnosticCheck =
        DiagnosticCheck(
            id = ID_OVERLAY,
            titleArabic = "الرسم فوق التطبيقات",
            state = if (inputs.readerInputs.overlayGranted) DiagnosticState.OK else DiagnosticState.MISSING,
            valueArabic = if (inputs.readerInputs.overlayGranted) "ممنوح" else "مرفوض",
            detailArabic = if (inputs.readerInputs.overlayGranted) {
                null
            } else {
                "الحكم مش هيظهر فوق شاشة أوبر/ديدي. امنح «الرسم فوق التطبيقات» من الإعدادات."
            },
        )

    private fun notificationsCheck(inputs: DiagnosticsInputs): DiagnosticCheck =
        DiagnosticCheck(
            id = ID_NOTIFICATIONS,
            titleArabic = "إشعارات التطبيق",
            state = if (inputs.readerInputs.notificationsGranted) DiagnosticState.OK else DiagnosticState.MISSING,
            valueArabic = if (inputs.readerInputs.notificationsGranted) "مسموحة" else "مرفوضة",
            detailArabic = if (inputs.readerInputs.notificationsGranted) {
                null
            } else {
                "من غير إشعارات، الخدمة مش هتقدر تفضل شغالة في الخلفية. اسمح بالإشعارات."
            },
        )

    private fun serviceCheck(inputs: DiagnosticsInputs): DiagnosticCheck =
        DiagnosticCheck(
            id = ID_SERVICE,
            titleArabic = "خدمة الحكم",
            state = if (inputs.readerInputs.serviceRunning) DiagnosticState.OK else DiagnosticState.MISSING,
            valueArabic = if (inputs.readerInputs.serviceRunning) "شغالة" else "واقفة",
            detailArabic = if (inputs.readerInputs.serviceRunning) {
                null
            } else {
                "اضغط «شغّل قارئ العروض» من كارت قارئ العروض."
            },
        )

    private fun profileCheck(inputs: DiagnosticsInputs): DiagnosticCheck =
        DiagnosticCheck(
            id = ID_PROFILE,
            titleArabic = "ملف السيارة",
            state = if (inputs.readerInputs.vehicleProfileReady) DiagnosticState.OK else DiagnosticState.MISSING,
            valueArabic = if (inputs.readerInputs.vehicleProfileReady) "مكتمل" else "ناقص",
            detailArabic = if (inputs.readerInputs.vehicleProfileReady) {
                null
            } else {
                "تكلفة الكيلومتر أو هدف الساعة ناقص — الحكم هيطلع «مش متأكد». ظبّطه من «ملف السيارة»."
            },
        )

    private fun rideAppsCheck(facts: List<RideAppFact>): DiagnosticCheck {
        val notFound = facts.filter { it.presence == RideAppPresence.NOT_FOUND }
        val notVisible = facts.filter { it.presence == RideAppPresence.NOT_VISIBLE }
        val installed = facts.filter { it.presence == RideAppPresence.INSTALLED }
        val value = facts.joinToString(" · ") { fact ->
            "${fact.label}: " + when (fact.presence) {
                RideAppPresence.INSTALLED -> fact.versionName ?: "متسطب"
                RideAppPresence.NOT_FOUND -> "مش متسطب"
                RideAppPresence.NOT_VISIBLE -> "مش ظاهر"
            }
        }
        val detail = when {
            notFound.isNotEmpty() ->
                "التطبيق اللي في السطر ده مش متسطب على الموبايل بنفس اسم الحزمة — القارئ مستحيل يشوف عروضه: ${notFound.joinToString(", ") { it.packageName }}"
            notVisible.isNotEmpty() ->
                "مش قادر أتأكد إن التطبيق متسطب من جوه التطبيق (أندرويد بيخفي التطبيقات من غير سطر queries في المانيفست) — ده مش دليل إنه مش موجود."
            else -> null
        }
        return DiagnosticCheck(
            id = ID_RIDE_APPS,
            titleArabic = "تطبيقات السواقة على الموبايل",
            state = when {
                notFound.isNotEmpty() -> DiagnosticState.MISSING
                notVisible.isNotEmpty() || installed.isEmpty() -> DiagnosticState.UNKNOWN
                else -> DiagnosticState.OK
            },
            valueArabic = value,
            detailArabic = detail,
        )
    }

    private fun eventsCheck(inputs: DiagnosticsInputs): DiagnosticCheck {
        val newest = inputs.offers.maxOfOrNull { it.receivedAtEpochMillis }
        return DiagnosticCheck(
            id = ID_EVENTS,
            titleArabic = "أحداث القراءة",
            state = when {
                inputs.inboxError != null -> DiagnosticState.UNKNOWN
                newest == null -> DiagnosticState.MISSING
                else -> DiagnosticState.OK
            },
            valueArabic = when {
                inputs.inboxError != null -> "المخزن مش مقروء"
                newest == null -> "مفيش ولا حدث"
                else -> "${inputs.offers.size} في المخزن · آخرهم ${DiagnosticClock.relative(inputs.nowEpochMillis, newest)}"
            },
            detailArabic = when {
                inputs.inboxError != null -> "قراءة المخزن فشلت: ${inputs.inboxError}"
                newest == null -> "ولا عرض واحد اتقرأ. لو المفاتيح كلها ✓ يبقى المشكلة في وصول أحداث الشاشة، مش في الصلاحيات."
                else -> null
            },
            countsAsBlocker = false,
        )
    }

    private fun row(
        event: RideOfferEvent,
        zone: ZoneId,
        verdict: DiagnosticVerdict?,
    ): DiagnosticOfferRow {
        val fare = event.fareAmount
        val distance = when {
            event.pickupDistanceKm != null && event.tripDistanceKm != null ->
                "استلام ${number(event.pickupDistanceKm)} · رحلة ${number(event.tripDistanceKm)} كم"
            event.distanceKm != null -> "${number(event.distanceKm)} كم"
            else -> "—"
        }
        return DiagnosticOfferRow(
            atEpochMillis = event.receivedAtEpochMillis,
            timeText = DiagnosticClock.timeText(event.receivedAtEpochMillis, zone),
            packageName = event.sourcePackage,
            providerText = providerText(event),
            fareText = if (fare == null) "—" else "${number(fare)} ج.م",
            distanceText = distance,
            verdictText = verdict?.text ?: "—",
            tone = verdict?.tone ?: DiagnosticTone.GREY,
            partial = event.parseStatus == RideOfferParseStatus.DETECTED_PARTIAL,
        )
    }

    private fun providerText(event: RideOfferEvent): String {
        val system = event.system
        return if (system == RideProviderSystem.UNKNOWN) {
            event.provider.displayName
        } else {
            "${event.provider.displayName} · ${system.arabicName}"
        }
    }

    private fun notes(inputs: DiagnosticsInputs, unknownCount: Int): List<String> = buildList {
        add("الجدول كله من مخزن قارئ العروض المشفّر، للقراءة فقط: الشاشة دي مش بتكتب في المخزن ولا بتمسح منه.")
        add("الحكم في الجدول محسوب بنفس محرك الحكم لحظة فتح الشاشة، لأن المخزن بيحفظ أرقام العرض مش نص الحكم اللي ظهر.")
        if (unknownCount > 0) {
            add("$unknownCount حاجة معلمة بـ؟ يعني مش قادر أتأكد منها من جوه التطبيق — مش معناها ناقصة.")
        }
        if (inputs.liveVerdictLine == null) {
            add("مفيش حكم ظاهر على الشاشة دلوقتي: يا إما مفيش عرض حالي، يا إما خدمة الحكم واقفة.")
        }
    }

    private fun number(value: Double): String = String.format(Locale.US, "%.1f", value)

    const val ID_ACCESSIBILITY = "a11y"
    const val ID_NOTIFICATION_ACCESS = "notification_access"
    const val ID_OVERLAY = "overlay"
    const val ID_NOTIFICATIONS = "notifications"
    const val ID_SERVICE = "service"
    const val ID_PROFILE = "profile"
    const val ID_RIDE_APPS = "ride_apps"
    const val ID_EVENTS = "events"
}

/** Time wording in one place, so the screen and the copied text never disagree. */
object DiagnosticClock {
    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.US)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss", Locale.US)

    fun timeText(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        timeFormatter.withZone(zone).format(Instant.ofEpochMilli(epochMillis))

    fun dateTimeText(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        dateTimeFormatter.withZone(zone).format(Instant.ofEpochMilli(epochMillis))

    fun relative(nowEpochMillis: Long, thenEpochMillis: Long): String {
        val deltaMillis = nowEpochMillis - thenEpochMillis
        if (deltaMillis < 0) return "وقت مستقبلي (ساعة الجهاز اتظبطت)"
        val seconds = deltaMillis / 1_000
        return when {
            seconds < 60 -> "دلوقتي"
            seconds < 3_600 -> "منذ ${seconds / 60} دقيقة"
            seconds < 86_400 -> "منذ ${seconds / 3_600} ساعة"
            else -> "منذ ${seconds / 86_400} يوم"
        }
    }
}

/**
 * A bounded ring of the last failures the app noticed.
 *
 * It exists because every failure on the offer path was swallowed by a
 * `runCatching` and left nothing to look at: a reader that reads nothing and a
 * reader that throws looked exactly the same. Writers are one call away
 * (`OfferReaderErrorLog.record(...)`), the ring never grows, and it holds text
 * the app wrote itself, never a rider's data.
 */
object OfferReaderErrorLog {
    const val MAX_ENTRIES = 8

    private val entries = ArrayDeque<DiagnosticErrorEntry>()

    @Synchronized
    fun record(
        source: String,
        message: String,
        atEpochMillis: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        val entry = DiagnosticErrorEntry(
            atEpochMillis = atEpochMillis,
            timeText = DiagnosticClock.timeText(atEpochMillis, zone),
            source = source.take(60),
            message = message.replace(Regex("""\s+"""), " ").trim().take(300),
        )
        entries.addLast(entry)
        while (entries.size > MAX_ENTRIES) entries.removeFirst()
    }

    @Synchronized
    fun latest(): DiagnosticErrorEntry? = entries.lastOrNull()

    @Synchronized
    fun all(): List<DiagnosticErrorEntry> = entries.toList()

    @Synchronized
    fun clear() = entries.clear()
}
