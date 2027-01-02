package com.mosaabai.fleetcommander.ui

import android.content.ComponentName
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mosaabai.fleetcommander.notifications.RideDistanceMeaning
import com.mosaabai.fleetcommander.notifications.RideOfferEvent
import com.mosaabai.fleetcommander.notifications.RideOfferEventBus
import com.mosaabai.fleetcommander.notifications.RideOfferInboxStore
import com.mosaabai.fleetcommander.notifications.RideOfferNotificationListenerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun RideOfferNotificationPanel() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context) { RideOfferInboxStore(context.applicationContext) }
    var accessEnabled by remember { mutableStateOf(hasNotificationAccess(context)) }
    var events by remember { mutableStateOf<List<RideOfferEvent>>(emptyList()) }
    var status by remember { mutableStateOf("القراءة محلية ومحدودة بإشعارات تطبيقي السائق فقط.") }

    LaunchedEffect(store) {
        runCatching { withContext(Dispatchers.IO) { store.load() } }
            .onSuccess { events = it }
            .onFailure { status = "تعذر فتح سجل عروض الرحلات المشفر." }
        RideOfferEventBus.events.collect { event ->
            val durableLatest = runCatching {
                withContext(Dispatchers.IO) {
                    store.load()
                        .sortedByDescending(RideOfferEvent::receivedAtEpochMillis)
                        .take(5)
                }
            }.getOrNull()
            events = durableLatest ?: (listOf(event) + events.filterNot { it.id == event.id })
                .sortedByDescending { it.receivedAtEpochMillis }
                .take(5)
            status = "تم تحديث أحدث العروض من السجل المشفر المحلي."
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = FleetDesignTokens.PanelShape,
        colors = CardDefaults.cardColors(containerColor = FleetDesignTokens.Surface),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("التقاط عروض Uber / DiDi", color = FleetDesignTokens.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Text(
                    if (accessEnabled) "الوصول مفعّل" else "الوصول غير مفعّل",
                    color = if (accessEnabled) FleetDesignTokens.Success else FleetDesignTokens.Warning,
                    fontSize = 10.sp,
                )
            }
            Text(
                "يقرأ التطبيق عنوان ونص إشعارات تطبيقي السائق فقط، ثم يحفظ السعر والمسافة ومسار الرحلة إن ظهرت. لا يتم التقاط إشعارات التطبيقات الأخرى.",
                color = FleetDesignTokens.TextSecondary,
                fontSize = 10.sp,
                lineHeight = 15.sp,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }.onFailure {
                            status = "تعذر فتح إعدادات الوصول للإشعارات على هذا الجهاز."
                        }
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (accessEnabled) "إعدادات الوصول" else "تفعيل الوصول", fontSize = 10.sp)
                }
                TextButton(
                    onClick = {
                        accessEnabled = hasNotificationAccess(context)
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) { store.load() } }
                                .onSuccess {
                                    events = it.sortedByDescending(RideOfferEvent::receivedAtEpochMillis).take(5)
                                    status = if (accessEnabled) {
                                        "تم تحديث الحالة وسجل العروض."
                                    } else {
                                        "لم يتم تفعيل الوصول بعد. فعّله من إعدادات Android ثم ارجع واضغط تحديث."
                                    }
                                }
                                .onFailure { status = "تعذر قراءة سجل عروض الرحلات." }
                        }
                    },
                ) {
                    Text("تحديث", fontSize = 10.sp)
                }
            }
            events.firstOrNull()?.let { event ->
                LatestOffer(event)
            } ?: Text("لم تُرصد عروض بعد.", color = FleetDesignTokens.TextMuted, fontSize = 10.sp)
            Text(status, color = FleetDesignTokens.TextMuted, fontSize = 9.sp, lineHeight = 13.sp)
        }
    }
}

@Composable
private fun LatestOffer(event: RideOfferEvent) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            "${event.provider.displayName} · ${if (event.parseStatus.name == "DETECTED_WITH_DETAILS") "عرض بتفاصيل جزئية" else "عرض يحتاج مراجعة"}",
            color = FleetDesignTokens.Accent,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
        )
        Text(
            "السعر: ${event.fareAmount?.let { String.format(Locale.US, "%.2f", it) + " " + (event.currency ?: "") } ?: "غير ظاهر في الإشعار"}",
            color = FleetDesignTokens.TextPrimary,
            fontSize = 10.sp,
        )
        Text(
            "المسافة: ${event.distanceKm?.let { String.format(Locale.US, "%.1f كم", it) + distanceMeaningLabel(event.distanceMeaning) } ?: "غير ظاهرة"}",
            color = FleetDesignTokens.TextPrimary,
            fontSize = 10.sp,
        )
        Text(
            "من: ${event.pickup ?: "غير ظاهر"}   ←   إلى: ${event.destination ?: "غير ظاهر"}",
            color = FleetDesignTokens.TextPrimary,
            fontSize = 10.sp,
        )
        Text(
            "يجب مراجعة تفاصيل العرض داخل تطبيق السائق؛ هذه القراءة لا تنفذ أي إجراء.",
            color = FleetDesignTokens.Warning,
            fontSize = 9.sp,
        )
    }
}

private fun distanceMeaningLabel(meaning: RideDistanceMeaning): String = when (meaning) {
    RideDistanceMeaning.UNKNOWN -> " · معنى المسافة غير محدد"
    RideDistanceMeaning.TO_PICKUP -> " · إلى الاستلام"
    RideDistanceMeaning.TRIP -> " · مسافة الرحلة"
}

private fun hasNotificationAccess(context: android.content.Context): Boolean {
    val enabledListeners = Settings.Secure.getString(
        context.contentResolver,
        "enabled_notification_listeners",
    ).orEmpty()
    val expected = ComponentName(context, RideOfferNotificationListenerService::class.java)
    return enabledListeners.split(':')
        .mapNotNull { ComponentName.unflattenFromString(it) }
        .any { it == expected }
}
