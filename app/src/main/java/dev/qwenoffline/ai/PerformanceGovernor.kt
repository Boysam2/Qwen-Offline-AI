package dev.qwenoffline.ai

/** Conservative policy: output speed is a requested ceiling, never a promise. */
data class RuntimeTuning(
    val requestedTokensPerSecond: Int = 12,
    val contextTokens: Int = 4096,
    val cpuThreads: Int = 4,
    val gpuOffloadLayers: Int = 99,
    val batchSize: Int = 128
)

data class EffectiveTuning(
    val tuning: RuntimeTuning,
    val reason: String,
    val throttled: Boolean,
    val modelMayNotFit: Boolean
)

object PerformanceGovernor {
    private const val MODEL_FILE_MB = 3_103L // GGUF file is listed as 3.03 GB; this is a planning estimate only.

    fun constrain(request: RuntimeTuning, device: DeviceProfile): EffectiveTuning {
        val usableRam = (device.availableRamMb - 900L).coerceAtLeast(0L)
        val hot = (device.thermalStatus ?: 0) >= 3
        val batteryLow = (device.batteryPercent ?: 100) < 15
        val critical = device.lowMemory || hot || batteryLow
        val modelMayNotFit = usableRam < MODEL_FILE_MB + 700L

        val contextCap = when {
            usableRam < 2_500 -> 1024
            usableRam < 3_500 -> 2048
            usableRam < 5_000 -> 4096
            usableRam < 7_000 -> 8192
            else -> 16384
        }
        val requestedThreads = request.cpuThreads.coerceIn(1, minOf(6, device.processorCount))
        val effective = request.copy(
            requestedTokensPerSecond = request.requestedTokensPerSecond.coerceIn(1, 120),
            contextTokens = minOf(request.contextTokens.coerceIn(512, 32768), contextCap),
            cpuThreads = if (critical) maxOf(1, requestedThreads / 2) else requestedThreads,
            batchSize = if (critical) minOf(request.batchSize, 64) else request.batchSize.coerceIn(16, 512)
        )
        val reason = when {
            modelMayNotFit -> "حافظهٔ آزاد برای بارگذاری امن مدل و Context احتمالاً کافی نیست؛ ابتدا حافظه آزاد کن یا مدل کوچک‌تری انتخاب کن."
            device.lowMemory -> "حالت محافظه‌کار: سیستم اندروید وضعیت کمبود حافظه گزارش کرده است."
            hot -> "حالت محافظ حرارتی: بار پردازشی کاهش یافته؛ محدودیت حرارتی دستگاه قابل دور زدن نیست."
            batteryLow -> "حالت کم‌مصرف: برای جلوگیری از تخلیهٔ سریع باتری، بودجهٔ پردازش کاهش یافته است."
            effective.contextTokens != request.contextTokens -> "Context بر اساس حافظهٔ آزاد محدود شده است."
            else -> "تنظیمات در محدودهٔ اولیه‌اند؛ نرخ واقعی پس از بنچمارک موتور تعیین می‌شود."
        }
        return EffectiveTuning(effective, reason, critical || effective.contextTokens != request.contextTokens, modelMayNotFit)
    }
}
