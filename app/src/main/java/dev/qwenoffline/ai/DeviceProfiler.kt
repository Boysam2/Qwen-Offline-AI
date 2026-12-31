package dev.qwenoffline.ai

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** Best-effort, read-only Android device telemetry. It does not change CPU/GPU clocks. */
data class DeviceProfile(
    val manufacturer: String,
    val model: String,
    val android: String,
    val abi: String,
    val totalRamMb: Long,
    val availableRamMb: Long,
    val lowMemory: Boolean,
    val thermalStatus: Int?,
    val batteryPercent: Int?,
    val processorCount: Int
)

object DeviceProfiler {
    fun read(context: Context): DeviceProfile {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(activityManager::getMemoryInfo)
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            context.getSystemService(PowerManager::class.java)?.currentThermalStatus
        } else null
        val batteryPercent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            .takeIf { it in 0..100 }

        return DeviceProfile(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            model = Build.MODEL.orEmpty(),
            android = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty(),
            totalRamMb = memory.totalMem / 1_048_576,
            availableRamMb = memory.availMem / 1_048_576,
            lowMemory = memory.lowMemory,
            thermalStatus = thermal,
            batteryPercent = batteryPercent,
            processorCount = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        )
    }
}
