package dev.qwenoffline.ai

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PerformanceGovernorTest {
    private fun profile(
        availableRamMb: Long = 6_000,
        lowMemory: Boolean = false,
        thermalStatus: Int? = 0,
        batteryPercent: Int? = 80,
        processorCount: Int = 8
    ) = DeviceProfile(
        manufacturer = "Test",
        model = "Device",
        android = "16",
        abi = "arm64-v8a",
        totalRamMb = 8_192,
        availableRamMb = availableRamMb,
        lowMemory = lowMemory,
        thermalStatus = thermalStatus,
        batteryPercent = batteryPercent,
        processorCount = processorCount
    )

    @Test fun contextIsCappedByAvailableMemory() {
        val result = PerformanceGovernor.constrain(
            RuntimeTuning(contextTokens = 16_384),
            profile(availableRamMb = 3_000)
        )
        assertEquals(1_024, result.tuning.contextTokens)
        assertTrue(result.throttled)
    }

    @Test fun thermalPressureReducesCpuAndBatch() {
        val result = PerformanceGovernor.constrain(
            RuntimeTuning(cpuThreads = 6, batchSize = 256),
            profile(thermalStatus = 4)
        )
        assertEquals(3, result.tuning.cpuThreads)
        assertEquals(64, result.tuning.batchSize)
        assertTrue(result.throttled)
    }

    @Test fun lowMemoryIsReportedAsPotentialModelFitRisk() {
        val result = PerformanceGovernor.constrain(
            RuntimeTuning(),
            profile(availableRamMb = 2_000, lowMemory = true)
        )
        assertTrue(result.modelMayNotFit)
        assertTrue(result.reason.isNotBlank())
    }

    @Test fun threadCountNeverExceedsDeviceCpuCount() {
        val result = PerformanceGovernor.constrain(
            RuntimeTuning(cpuThreads = 6),
            profile(processorCount = 2)
        )
        assertEquals(2, result.tuning.cpuThreads)
    }

    @Test fun requestedSpeedIsClampedToSupportedUiRange() {
        val result = PerformanceGovernor.constrain(
            RuntimeTuning(requestedTokensPerSecond = 500),
            profile()
        )
        assertEquals(120, result.tuning.requestedTokensPerSecond)
        assertFalse(result.reason.isBlank())
    }
}
