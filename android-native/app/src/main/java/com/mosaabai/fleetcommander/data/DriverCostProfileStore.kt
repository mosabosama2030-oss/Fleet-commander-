package com.mosaabai.fleetcommander.data

import android.content.Context
import com.mosaabai.fleetcommander.core.DriverCostProfile

/** Small, local-only preference store for the driver's explicit cost assumptions. */
class DriverCostProfileStore(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences(
        PREFERENCES_NAME,
        Context.MODE_PRIVATE,
    )

    fun load(): DriverCostProfile = DriverCostProfile(
        fuelPriceEgpPerLiter = preferences.number(KEY_FUEL_PRICE),
        fuelEfficiencyKmPerLiter = preferences.number(KEY_FUEL_EFFICIENCY),
        uberPlatformFeePercent = preferences.number(KEY_UBER_PLATFORM_FEE),
        didiPlatformFeePercent = preferences.number(KEY_DIDI_PLATFORM_FEE),
        vehicleReserveEgpPerKm = preferences.number(KEY_VEHICLE_RESERVE),
        averageSpeedKmh = preferences.number(KEY_AVERAGE_SPEED),
        additionalWaitBufferMinutes = preferences.number(KEY_ADDITIONAL_WAIT),
        otherTripCostEgp = preferences.number(KEY_OTHER_COST),
        targetNetEgpPerHour = preferences.number(KEY_TARGET_NET_PER_HOUR),
    )

    fun save(profile: DriverCostProfile) {
        preferences.edit()
            .writeNumber(KEY_FUEL_PRICE, profile.fuelPriceEgpPerLiter)
            .writeNumber(KEY_FUEL_EFFICIENCY, profile.fuelEfficiencyKmPerLiter)
            .writeNumber(KEY_UBER_PLATFORM_FEE, profile.uberPlatformFeePercent)
            .writeNumber(KEY_DIDI_PLATFORM_FEE, profile.didiPlatformFeePercent)
            .writeNumber(KEY_VEHICLE_RESERVE, profile.vehicleReserveEgpPerKm)
            .writeNumber(KEY_AVERAGE_SPEED, profile.averageSpeedKmh)
            .writeNumber(KEY_ADDITIONAL_WAIT, profile.additionalWaitBufferMinutes)
            .writeNumber(KEY_OTHER_COST, profile.otherTripCostEgp)
            .writeNumber(KEY_TARGET_NET_PER_HOUR, profile.targetNetEgpPerHour)
            .apply()
    }

    fun clear() {
        preferences.edit().clear().apply()
    }

    private fun android.content.SharedPreferences.number(key: String): Double? =
        getString(key, null)?.toDoubleOrNull()?.takeIf { it.isFinite() }

    private fun android.content.SharedPreferences.Editor.writeNumber(
        key: String,
        value: Double?,
    ): android.content.SharedPreferences.Editor = apply {
        if (value == null || !value.isFinite()) remove(key)
        else putString(key, value.toString())
    }

    companion object {
        private const val PREFERENCES_NAME = "fleet_commander_driver_cost_profile_v1"
        private const val KEY_FUEL_PRICE = "fuel_price_egp_per_liter"
        private const val KEY_FUEL_EFFICIENCY = "fuel_efficiency_km_per_liter"
        private const val KEY_UBER_PLATFORM_FEE = "uber_platform_fee_percent"
        private const val KEY_DIDI_PLATFORM_FEE = "didi_platform_fee_percent"
        private const val KEY_VEHICLE_RESERVE = "vehicle_reserve_egp_per_km"
        private const val KEY_AVERAGE_SPEED = "average_speed_kmh"
        private const val KEY_ADDITIONAL_WAIT = "additional_wait_buffer_minutes"
        private const val KEY_OTHER_COST = "other_trip_cost_egp"
        private const val KEY_TARGET_NET_PER_HOUR = "target_net_egp_per_hour"
    }
}
