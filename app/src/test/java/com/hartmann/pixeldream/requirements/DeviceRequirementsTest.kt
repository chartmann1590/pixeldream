package com.hartmann.pixeldream.requirements


import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test


class DeviceRequirementsTest {


    private fun specs(
        totalRamBytes: Long = DeviceRequirements.MIN_RAM_BYTES,
        freeStorageBytes: Long = DeviceRequirements.MIN_FREE_STORAGE_BYTES,
        installedModelBytes: Long = 0L,
        cpuCores: Int = DeviceRequirements.MIN_CPU_CORES,
        is64Bit: Boolean = true,
        androidApi: Int = DeviceRequirements.MIN_API,
    ) = DeviceSpecs(
        totalRamBytes = totalRamBytes,
        freeStorageBytes = freeStorageBytes,
        installedModelBytes = installedModelBytes,
        cpuCores = cpuCores,
        is64Bit = is64Bit,
        androidApi = androidApi,
    )


    private fun check(report: RequirementReport, label: String): RequirementCheck =
        report.checks.first { it.label == label }


    @Test
    fun `device below minimum RAM fails the RAM check`() {
        val report = DeviceRequirements.evaluate(
            specs(totalRamBytes = 4L * 1024 * 1024 * 1024),
        )
        assertFalse(report.meetsMinimum)
        assertFalse(check(report, "RAM").passed)
    }


    @Test
    fun `device meeting all minimums passes`() {
        val report = DeviceRequirements.evaluate(specs())
        assertTrue(report.meetsMinimum)
        assertTrue(report.checks.all { it.passed })
    }


    @Test
    fun `exactly at minimum values passes`() {
        val report = DeviceRequirements.evaluate(
            specs(
                totalRamBytes = DeviceRequirements.MIN_RAM_BYTES,
                freeStorageBytes = DeviceRequirements.MIN_FREE_STORAGE_BYTES,
                cpuCores = DeviceRequirements.MIN_CPU_CORES,
                is64Bit = true,
                androidApi = DeviceRequirements.MIN_API,
            ),
        )
        assertTrue(report.meetsMinimum)
    }


    @Test
    fun `storage below minimum fails`() {
        val report = DeviceRequirements.evaluate(
            specs(freeStorageBytes = DeviceRequirements.MIN_FREE_STORAGE_BYTES - 1),
        )
        assertFalse(report.meetsMinimum)
        assertFalse(check(report, "Free storage").passed)
        assertTrue(check(report, "RAM").passed)
    }


    @Test
    fun `installed models count toward the storage requirement`() {
        val report = DeviceRequirements.evaluate(
            specs(
                freeStorageBytes = 2L * 1024 * 1024 * 1024,
                installedModelBytes = 4L * 1024 * 1024 * 1024,
            ),
        )
        assertTrue(report.meetsMinimum)
        assertTrue(check(report, "Free storage").passed)
    }


    @Test
    fun `free plus installed storage below minimum fails`() {
        val report = DeviceRequirements.evaluate(
            specs(
                freeStorageBytes = 1L * 1024 * 1024 * 1024,
                installedModelBytes = 1L * 1024 * 1024 * 1024,
            ),
        )
        assertFalse(report.meetsMinimum)
        assertFalse(check(report, "Free storage").passed)
    }


    @Test
    fun `evaluate produces one check per requirement`() {
        val report = DeviceRequirements.evaluate(specs())
        assertEquals(
            listOf("Android version", "RAM", "Processor", "CPU cores", "Free storage"),
            report.checks.map { it.label },
        )
    }


    @Test
    fun `device below minimum Android API fails the OS check`() {
        val report = DeviceRequirements.evaluate(specs(androidApi = DeviceRequirements.MIN_API - 1))
        assertFalse(report.meetsMinimum)
        assertFalse(check(report, "Android version").passed)
    }


    @Test
    fun `formatBytes renders gigabytes with one decimal`() {
        assertEquals("6.0 GB", DeviceRequirements.formatBytes(6L * 1024 * 1024 * 1024))
        assertEquals("3.8 GB", DeviceRequirements.formatBytes((3.8 * 1024 * 1024 * 1024).toLong()))
    }


    // ---- Gate tests (low-end device hard gate) ----


    private fun gate(specs: DeviceSpecs): GateResult =
        DeviceRequirements.gateWithSpecs(specs, DeviceRequirements.evaluate(specs))


    @Test
    fun `gate passes a device meeting all recommendations`() {
        val result = gate(
            specs(
                totalRamBytes = DeviceRequirements.REC_RAM_BYTES,
                freeStorageBytes = DeviceRequirements.REC_EFFECTIVE_FREE_STORAGE_BYTES,
                androidApi = DeviceRequirements.REC_API,
            ),
        )
        assertEquals(GateDecision.PASS, result.decision)
        assertTrue(result.failedMinimums.isEmpty())
        assertTrue(result.missedRecommendations.isEmpty())
    }


    @Test
    fun `device exactly at minimums warns instead of blocking`() {
        // 6 GB RAM / API 29 / 5 GB storage meet the minimums but miss every
        // recommendation: must be WARN, never BLOCKED.
        val result = gate(specs())
        assertEquals(GateDecision.WARN, result.decision)
        assertTrue(result.failedMinimums.isEmpty())
        assertEquals(
            listOf("RAM", "Android version", "Free storage"),
            result.missedRecommendations.map { it.label },
        )
    }


    @Test
    fun `gate blocks when a minimum fails`() {
        val result = gate(specs(totalRamBytes = 4L * 1024 * 1024 * 1024))
        assertEquals(GateDecision.BLOCKED, result.decision)
        assertEquals(listOf("RAM"), result.failedMinimums.map { it.label })
        // No recommendations reported when blocked; the blocked screen lists
        // the failed minimums instead.
        assertTrue(result.missedRecommendations.isEmpty())
    }


    @Test
    fun `gate blocks on any failed minimum even if recommendations are met`() {
        val result = gate(specs(is64Bit = false))
        assertEquals(GateDecision.BLOCKED, result.decision)
        assertEquals(listOf("Processor"), result.failedMinimums.map { it.label })
    }


    @Test
    fun `gate warns when RAM is below recommendation but above minimum`() {
        val result = gate(
            specs(
                totalRamBytes = 7L * 1024 * 1024 * 1024,
                freeStorageBytes = DeviceRequirements.REC_EFFECTIVE_FREE_STORAGE_BYTES,
                androidApi = DeviceRequirements.REC_API,
            ),
        )
        assertEquals(GateDecision.WARN, result.decision)
        assertEquals(listOf("RAM"), result.missedRecommendations.map { it.label })
    }


    @Test
    fun `gate warns when API is below recommendation but above minimum`() {
        val result = gate(
            specs(
                totalRamBytes = DeviceRequirements.REC_RAM_BYTES,
                freeStorageBytes = DeviceRequirements.REC_EFFECTIVE_FREE_STORAGE_BYTES,
                androidApi = DeviceRequirements.REC_API - 1,
            ),
        )
        assertEquals(GateDecision.WARN, result.decision)
        assertEquals(listOf("Android version"), result.missedRecommendations.map { it.label })
    }


    @Test
    fun `gate warns when effective free storage is below recommendation`() {
        val result = gate(
            specs(
                totalRamBytes = DeviceRequirements.REC_RAM_BYTES,
                freeStorageBytes = 6L * 1024 * 1024 * 1024,
                installedModelBytes = 0L,
                androidApi = DeviceRequirements.REC_API,
            ),
        )
        assertEquals(GateDecision.WARN, result.decision)
        assertEquals(listOf("Free storage"), result.missedRecommendations.map { it.label })
    }


    @Test
    fun `installed models count toward the recommended storage too`() {
        // 6 GB free + 2 GB installed models = 8 GB effective: meets the
        // recommendation, no storage warning.
        val result = gate(
            specs(
                freeStorageBytes = 6L * 1024 * 1024 * 1024,
                installedModelBytes = 2L * 1024 * 1024 * 1024,
                androidApi = DeviceRequirements.REC_API,
            ),
        )
        assertEquals(GateDecision.WARN, result.decision) // RAM/API still default to minimums
        assertTrue(result.missedRecommendations.none { it.label == "Free storage" })
    }


    @Test
    fun `gate collects all missed recommendations`() {
        val result = gate(
            specs(
                totalRamBytes = 7L * 1024 * 1024 * 1024,
                freeStorageBytes = 6L * 1024 * 1024 * 1024,
                androidApi = 31,
            ),
        )
        assertEquals(GateDecision.WARN, result.decision)
        assertEquals(
            listOf("RAM", "Android version", "Free storage"),
            result.missedRecommendations.map { it.label },
        )
    }


    @Test
    fun `report-only gate blocks on failed minimums`() {
        val report = DeviceRequirements.evaluate(specs(cpuCores = 4))
        val result = DeviceRequirements.gate(report)
        assertEquals(GateDecision.BLOCKED, result.decision)
        assertEquals(listOf("CPU cores"), result.failedMinimums.map { it.label })
    }


    @Test
    fun `report-only gate passes a clean report`() {
        val report = DeviceRequirements.evaluate(specs())
        val result = DeviceRequirements.gate(report)
        assertEquals(GateDecision.PASS, result.decision)
    }
}
