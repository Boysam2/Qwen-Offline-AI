package dev.qwenoffline.ai

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

data class DeviceProfile(val device: String, val android: String, val abi: String, val totalRamMb: Long, val freeRamMb: Long, val lowMemory: Boolean, val thermalStatus: Int?, val batteryPercent: Int?, val cpuCount: Int)

object DeviceProfiler {
    fun read(context: Context): DeviceProfile {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memory = ActivityManager.MemoryInfo().also(am::getMemoryInfo)
        val battery = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val power = context.getSystemService(PowerManager::class.java)
        val thermal = if (Build.VERSION.SDK_INT >= 29) power?.currentThermalStatus else null
        val percent = battery.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }
        return DeviceProfile("${Build.MANUFACTURER} ${Build.MODEL}", "${Build.VERSION.RELEASE} / API ${Build.VERSION.SDK_INT}", Build.SUPPORTED_ABIS.firstOrNull().orEmpty(), memory.totalMem / 1_048_576, memory.availMem / 1_048_576, memory.lowMemory, thermal, percent, Runtime.getRuntime().availableProcessors().coerceAtLeast(1))
    }
}
