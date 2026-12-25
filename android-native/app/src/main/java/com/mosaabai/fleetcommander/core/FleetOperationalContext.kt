package com.mosaabai.fleetcommander.core

import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.operations.VehicleOperatingProfile
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationEngine
import com.mosaabai.fleetcommander.operations.VehicleRentalAllocationStatus
import com.mosaabai.fleetcommander.operations.VehicleRentalMode
import java.util.Locale

/**
 * Builds a short, privacy-limited operational summary for an explicitly approved LLM request.
 * No route addresses, raw coordinates, notification bodies, credentials, or chat history.
 * Missing values remain unknown rather than zero.
 */
object FleetOperationalContext {
    const val MAX_LIVE_OFFER_AGE_MILLIS = 90_000L

    fun build(
        nowEpochMillis: Long,
        activeShift: ShiftSession?,
        latestOffer: RideOfferEvent?,
        vehicleProfile: VehicleOperatingProfile?,
    ): String {
        require(nowEpochMillis >= 0L) { "Current time cannot be negative" }
        val lines = mutableListOf<String>()

        activeShift
            ?.takeIf { it.endedAtEpochMillis == null && it.startedAtEpochMillis <= nowEpochMillis }
            ?.let { shift ->
                val elapsedMinutes = ShiftSessionPolicy.activeElapsedMillis(shift, nowEpochMillis) / 60_000L
                val phase = if (shift.pauseStartedAtEpochMillis != null) "متوقف مؤقتًا" else "نشط"
                lines += "الشيفت: $phase؛ زمن العمل الفعلي المسجل نحو $elapsedMinutes دقيقة."
            }

        latestOffer
            ?.takeIf { isFreshOffer(it, nowEpochMillis) }
            ?.let { offer ->
                val details = mutableListOf<String>()
                details += "المصدر ${offer.provider.displayName}"
                offer.fareAmount
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?.let { fare ->
                        val currency = offer.currency ?: "عملة غير مؤكدة"
                        details += "قيمة ظاهرة ${String.format(Locale.US, "%.2f", fare)} $currency"
                    }
                offer.distanceKm
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?.let { distance ->
                        val meaning = when (offer.distanceMeaning) {
                            RideDistanceMeaning.TO_PICKUP -> "مسافة الوصول للاستلام"
                            RideDistanceMeaning.TRIP -> "مسافة الرحلة"
                            RideDistanceMeaning.UNKNOWN -> "مسافة غير محددة النوع"
                        }
                        details += "$meaning ${String.format(Locale.US, "%.1f", distance)} كم"
                    }
                val ageSeconds = (nowEpochMillis - offer.receivedAtEpochMillis) / 1_000L
                details += "عمر الإشارة $ageSeconds ثانية"
                lines += "آخر إشارة عرض حديثة: ${details.joinToString("؛ ")}. الحقول غير الظاهرة غير متاحة."
            }

        vehicleProfile?.let { profile ->
            val configured = mutableListOf<String>()
            profile.fuelConsumptionLitersPer100Km
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { configured += "استهلاك الوقود ${String.format(Locale.US, "%.1f", it)} لتر/100 كم" }
            profile.fuelPriceEgpPerLiter
                ?.takeIf { it.isFinite() && it > 0.0 }
                ?.let { configured += "سعر الوقود ${String.format(Locale.US, "%.2f", it)} جنيه/لتر" }
            profile.blendedFuelCostEgpPerKm
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { configured += "تكلفة الوقود المجمعة ${String.format(Locale.US, "%.2f", it)} جنيه/كم" }
            val rentalRate = VehicleRentalAllocationEngine.rate(profile)
            when (rentalRate.status) {
                VehicleRentalAllocationStatus.READY -> {
                    val modeText = if (rentalRate.rentalMode == VehicleRentalMode.PER_SHIFT) "لكل وردية" else "لليوم الكامل"
                    configured += "إيجار السيارة ${String.format(Locale.US, "%.2f", rentalRate.periodAmountEgp)} جنيه $modeText"
                }
                VehicleRentalAllocationStatus.NO_RENT_CONFIRMED ->
                    configured += "الإيجار: السائق أكد صراحةً عدم وجود إيجار"
                VehicleRentalAllocationStatus.NEEDS_DATA ->
                    configured += "الإيجار: وضع الإيجار أو مدة التغطية يحتاج إلى استكمال"
                VehicleRentalAllocationStatus.INVALID_INPUT ->
                    configured += "الإيجار: مدخلات غير صالحة"
            }
            profile.maintenanceCostEgpPerKm
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { configured += "صيانة ${String.format(Locale.US, "%.2f", it)} جنيه/كم" }
            profile.minimumNetPerHourEgp
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { configured += "هدف صافي الساعة ${String.format(Locale.US, "%.2f", it)} جنيه" }
            profile.minimumNetPerKmEgp
                ?.takeIf { it.isFinite() && it >= 0.0 }
                ?.let { configured += "هدف صافي الكيلومتر ${String.format(Locale.US, "%.2f", it)} جنيه" }
            if (configured.isNotEmpty()) {
                lines += "إعدادات السيارة التي أدخلها السائق: ${configured.joinToString("؛ ")}."
            }
        }

        return lines.joinToString("\n")
    }

    fun attach(userPrompt: String, operationalContext: String): String {
        val cleanPrompt = userPrompt.trim()
        val context = operationalContext.trim()
        if (context.isEmpty()) return cleanPrompt
        return buildString {
            append("سياق تشغيلي محلي محدود من Fleet Commander (ليس مصدرًا لحظيًا مضمونًا، ولا يحتوي عناوين أو إحداثيات):\n")
            append(context)
            append("\nاستخدم البيانات المذكورة فقط، وصرّح بأي بيانات ناقصة ولا تستنتجها.\n")
            append("سؤال السائق: ")
            append(cleanPrompt)
        }
    }

    private fun isFreshOffer(offer: RideOfferEvent, nowEpochMillis: Long): Boolean {
        if (offer.receivedAtEpochMillis < 0L || offer.receivedAtEpochMillis > nowEpochMillis) return false
        if (nowEpochMillis - offer.receivedAtEpochMillis > MAX_LIVE_OFFER_AGE_MILLIS) return false
        if (offer.sourcePackage != offer.provider.packageName) return false
        return offer.fareAmount == null || (offer.fareAmount.isFinite() && offer.fareAmount > 0.0)
    }
}
