package dev.qwenoffline.ai

data class RuntimeTuning(val targetTokensPerSecond: Int = 12, val contextTokens: Int = 4096, val cpuThreads: Int = 4, val batchSize: Int = 128)
data class EffectiveTuning(val tuning: RuntimeTuning, val reason: String, val modelMayNotFit: Boolean)

object PerformanceGovernor {
    private const val MODEL_MB = 3103L
    fun constrain(request: RuntimeTuning, device: DeviceProfile): EffectiveTuning {
        val usable = (device.freeRamMb - 900).coerceAtLeast(0)
        val hot = (device.thermalStatus ?: 0) >= 3
        val lowBattery = (device.batteryPercent ?: 100) < 15
        val critical = device.lowMemory || hot || lowBattery
        val cap = when { usable < 2500 -> 1024; usable < 3500 -> 2048; usable < 5000 -> 4096; usable < 7000 -> 8192; else -> 16384 }
        val adjusted = request.copy(targetTokensPerSecond = request.targetTokensPerSecond.coerceIn(1, 120), contextTokens = minOf(request.contextTokens.coerceIn(512, 32768), cap), cpuThreads = request.cpuThreads.coerceIn(1, device.cpuCount).let { if (critical) maxOf(1, it / 2) else it }, batchSize = if (critical) minOf(request.batchSize, 64) else request.batchSize.coerceIn(16, 512))
        val reason = when { usable < MODEL_MB + 700 -> "حافظهٔ آزاد احتمالاً برای مدل و context کافی نیست."; hot -> "بار پردازشی به‌دلیل وضعیت حرارتی کاهش یافت."; device.lowMemory -> "اندروید کمبود حافظه گزارش کرده است."; lowBattery -> "حالت کم‌مصرف فعال شد."; else -> "تنظیمات اولیه؛ سرعت واقعی نیازمند بنچمارک است." }
        return EffectiveTuning(adjusted, reason, usable < MODEL_MB + 700)
    }
}
