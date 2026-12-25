package com.hartmann.pixeldream.requirements


import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.io.File


/**
 * Device system requirements for PixelDream.
 *
 * PixelDream generates images with AI models that run entirely on the device,
 * so the phone needs enough memory, storage, and CPU headroom. [collectSpecs]
 * reads the live device values, while [evaluate] is a pure function over
 * [DeviceSpecs] so the pass/fail logic is unit-testable without the Android
 * framework.
 *
 * Storage is measured on the volume that holds the downloaded models (the app's
 * external files directory, where ModelStorage keeps them), and bytes already
 * occupied by downloaded models count toward the requirement: the 5 GB covers
 * the one-time ~4.1 GB model download, so a device must not start warning after
 * it has successfully downloaded the models it needs.
 */
data class DeviceSpecs(
    val totalRamBytes: Long,
    val freeStorageBytes: Long,
    val installedModelBytes: Long = 0L,
    val cpuCores: Int,
    val is64Bit: Boolean,
    val androidApi: Int,
)


data class RequirementCheck(
    val label: String,
    val required: String,
    val actual: String,
    val passed: Boolean,
)


data class RequirementReport(val checks: List<RequirementCheck>) {
    val meetsMinimum: Boolean get() = checks.all { it.passed }
}


/**
 * Outcome of the low-end device gate (see [DeviceRequirements.gate]).
 *
 * [BLOCKED] means at least one minimum requirement failed: the app refuses to
 * run and shows the unsupported-device screen. [WARN] means every minimum is
 * met but at least one recommended threshold is missed: the app runs and shows
 * a dismissible warning once. [PASS] means the device meets all recommendations.
 */
enum class GateDecision { PASS, WARN, BLOCKED }


/**
 * A single recommended (non-blocking) threshold check. Same shape as
 * [RequirementCheck] minus the pass/fail flag, so the UI can render warnings
 * uniformly.
 */
data class RecommendationCheck(
    val label: String,
    val recommended: String,
    val actual: String,
)


/**
 * Result of [DeviceRequirements.gate]: the decision plus the data the UI needs
 * to render either the blocked screen (failed minimum checks) or the warning
 * dialog (missed recommendations).
 */
data class GateResult(
    val decision: GateDecision,
    val failedMinimums: List<RequirementCheck>,
    val missedRecommendations: List<RecommendationCheck>,
)


object DeviceRequirements {
    const val MIN_RAM_BYTES = 6L * 1024 * 1024 * 1024
    const val MIN_FREE_STORAGE_BYTES = 5L * 1024 * 1024 * 1024
    const val MIN_CPU_CORES = 8
    const val MIN_API = 29

    // Recommended (non-blocking) thresholds. Devices below these still run, but
    // get a dismissible warning because generation will be slow or unstable.
    const val REC_RAM_BYTES = 8L * 1024 * 1024 * 1024
    const val REC_API = 33
    const val REC_EFFECTIVE_FREE_STORAGE_BYTES = 8L * 1024 * 1024 * 1024


    fun collectSpecs(context: Context): DeviceSpecs {
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager.getMemoryInfo(memoryInfo)
        return DeviceSpecs(
            totalRamBytes = memoryInfo.totalMem,
            freeStorageBytes = freeStorageOnModelsVolume(context),
            installedModelBytes = installedModelBytes(context),
            cpuCores = Runtime.getRuntime().availableProcessors(),
            is64Bit = Build.SUPPORTED_64_BIT_ABIS.isNotEmpty(),
            androidApi = Build.VERSION.SDK_INT,
        )
    }


    /**
     * Free bytes on the volume that holds the downloaded models. Models are stored under the
     * app's external files directory, which can be a different volume than the internal data
     * directory, so the check measures that volume. Never throws: falls back to the data
     * directory, then to 0 (failing the check instead of crashing the caller).
     */
    private fun freeStorageOnModelsVolume(context: Context): Long {
        val modelsPath = context.getExternalFilesDir(null)?.absolutePath
        if (modelsPath != null) {
            runCatching { StatFs(modelsPath).availableBytes }.onSuccess { return it }
        }
        return runCatching { StatFs(Environment.getDataDirectory().path).availableBytes }
            .getOrDefault(0L)
    }


    /**
     * Bytes already occupied by downloaded models. These count toward the storage requirement,
     * which exists to cover the one-time model download.
     */
    private fun installedModelBytes(context: Context): Long {
        val modelsRoot = context.getExternalFilesDir(null)?.let { File(it, "models") } ?: return 0L
        return runCatching {
            modelsRoot.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }


    fun evaluate(specs: DeviceSpecs): RequirementReport = RequirementReport(
        listOf(
            RequirementCheck(
                label = "Android version",
                required = "Android 10 (API 29) or higher",
                actual = apiLabel(specs.androidApi),
                passed = specs.androidApi >= MIN_API,
            ),
            RequirementCheck(
                label = "RAM",
                required = "6 GB RAM",
                actual = "${formatBytes(specs.totalRamBytes)} RAM",
                passed = specs.totalRamBytes >= MIN_RAM_BYTES,
            ),
            RequirementCheck(
                label = "Processor",
                required = "64-bit ARM (arm64-v8a)",
                actual = if (specs.is64Bit) "64-bit ARM" else "32-bit ARM",
                passed = specs.is64Bit,
            ),
            RequirementCheck(
                label = "CPU cores",
                required = "8 (octa-core) or more",
                actual = "${specs.cpuCores} cores",
                passed = specs.cpuCores >= MIN_CPU_CORES,
            ),
            RequirementCheck(
                label = "Free storage",
                required = "5 GB free storage",
                actual = buildString {
                    append("${formatBytes(specs.freeStorageBytes)} free")
                    if (specs.installedModelBytes > 0L) {
                        append(" (+ ${formatBytes(specs.installedModelBytes)} in downloaded models)")
                    }
                },
                passed = specs.freeStorageBytes + specs.installedModelBytes >= MIN_FREE_STORAGE_BYTES,
            ),
        ),
    )


    fun evaluateDevice(context: Context): RequirementReport = evaluate(collectSpecs(context))


    /**
     * Pure low-end device gate. [report] comes from [evaluate]; the decision is:
     * - BLOCKED if any minimum check failed (the app must not run on hardware
     *   that cannot host the models at all).
     * - WARN if all minimums pass but any recommendation is missed:
     *   - RAM below 8 GB
     *   - Android API below 33
     *   - effective free storage (free + already-downloaded models) below 8 GB
     * - PASS otherwise.
     */
    fun gate(report: RequirementReport): GateResult {
        val failed = report.checks.filter { !it.passed }
        return if (failed.isEmpty()) {
            GateResult(GateDecision.PASS, emptyList(), emptyList())
        } else {
            GateResult(GateDecision.BLOCKED, failed, emptyList())
        }
    }


    /**
     * Full gate with access to the raw [specs]: BLOCKED if any minimum failed,
     * WARN if any recommendation is missed, PASS otherwise. This is the variant
     * the app uses at startup, because recommendations need the raw numbers
     * (labels alone are not a reliable source).
     */
    fun gateWithSpecs(specs: DeviceSpecs, report: RequirementReport): GateResult {
        val failed = report.checks.filter { !it.passed }
        if (failed.isNotEmpty()) {
            return GateResult(GateDecision.BLOCKED, failed, emptyList())
        }
        val missed = mutableListOf<RecommendationCheck>()
        if (specs.totalRamBytes < REC_RAM_BYTES) {
            missed += RecommendationCheck(
                label = "RAM",
                recommended = "8 GB RAM recommended",
                actual = "${formatBytes(specs.totalRamBytes)} RAM",
            )
        }
        if (specs.androidApi < REC_API) {
            missed += RecommendationCheck(
                label = "Android version",
                recommended = "Android 13 (API 33) or higher recommended",
                actual = apiLabel(specs.androidApi),
            )
        }
        val effectiveFree = specs.freeStorageBytes + specs.installedModelBytes
        if (effectiveFree < REC_EFFECTIVE_FREE_STORAGE_BYTES) {
            missed += RecommendationCheck(
                label = "Free storage",
                recommended = "8 GB free storage recommended",
                actual = buildString {
                    append("${formatBytes(specs.freeStorageBytes)} free")
                    if (specs.installedModelBytes > 0L) {
                        append(" (+ ${formatBytes(specs.installedModelBytes)} in downloaded models)")
                    }
                },
            )
        }
        return GateResult(
            decision = if (missed.isEmpty()) GateDecision.PASS else GateDecision.WARN,
            failedMinimums = emptyList(),
            missedRecommendations = missed,
        )
    }


    fun formatBytes(bytes: Long): String = "%.1f GB".format(bytes / 1_073_741_824.0)


    private fun apiLabel(api: Int): String = when (api) {
        29 -> "Android 10"
        30 -> "Android 11"
        31 -> "Android 12"
        32 -> "Android 12L"
        33 -> "Android 13"
        34 -> "Android 14"
        35 -> "Android 15"
        36 -> "Android 16"
        else -> "Android (API $api)"
    }
}
