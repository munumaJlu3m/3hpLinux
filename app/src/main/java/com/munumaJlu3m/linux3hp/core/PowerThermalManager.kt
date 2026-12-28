package com.munumaJlu3m.linux3hp.core

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.util.Locale

class PowerThermalManager(private val context: Context) {

    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    @Volatile
    private var previouslyThrottled = false

    fun sample(profile: PowerProfile, thresholdC: Int): ThermalSnapshot {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val rawTemp = intent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
        val tempC = rawTemp / 10f
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.coerceAtLeast(1) ?: 100
        val batteryPct = if (level >= 0) (level * 100 / scale).coerceIn(0, 100) else 100
        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val thermalStatus = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else {
            0
        }

        val computed = evaluate(
            tempC = tempC,
            batteryPct = batteryPct,
            charging = charging,
            thermalStatus = thermalStatus,
            profile = profile,
            thresholdC = thresholdC,
            wasThrottled = previouslyThrottled
        )
        previouslyThrottled = computed.throttled
        return computed
    }

    companion object {
        fun evaluate(
            tempC: Float,
            batteryPct: Int,
            charging: Boolean,
            thermalStatus: Int,
            profile: PowerProfile,
            thresholdC: Int,
            wasThrottled: Boolean
        ): ThermalSnapshot {
            val hotTrigger = tempC >= thresholdC.toFloat() || thermalStatus >= 3
            val coolRelease = tempC <= (thresholdC - 2f) && thermalStatus <= 1
            val throttled = if (wasThrottled) !coolRelease else hotTrigger
            val lowBattery = !charging && batteryPct <= 15

            val reason = when {
                tempC >= thresholdC.toFloat() -> "Temp ${String.format(Locale.US, "%.1f", tempC)}°C"
                thermalStatus >= 3 -> "Thermal L$thermalStatus"
                lowBattery -> "Low battery $batteryPct%"
                else -> ""
            }

            val maxFps = when {
                throttled -> 18
                lowBattery -> 24
                else -> profile.maxFps
            }
            val streamFps = when {
                throttled -> 15
                lowBattery -> 15
                else -> profile.streamFps
            }
            val bitrate = when {
                throttled -> 900_000
                lowBattery -> 1_100_000
                else -> profile.bitrateBps
            }

            return ThermalSnapshot(
                batteryTempC = tempC,
                batteryLevel = batteryPct,
                isCharging = charging,
                androidThermalStatus = thermalStatus,
                throttled = throttled,
                effectiveMaxFps = maxFps,
                effectiveStreamFps = streamFps,
                effectiveBitrateBps = bitrate,
                reason = reason
            )
        }
    }
}
