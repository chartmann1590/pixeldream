package com.hartmann.pixeldream

import android.app.Activity
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hartmann.pixeldream.ads.ConsentManager
import com.google.android.gms.ads.MobileAds
import com.hartmann.pixeldream.onboarding.OnboardingNavGraph
import com.hartmann.pixeldream.requirements.DeviceRequirements
import com.hartmann.pixeldream.requirements.DeviceSpecs
import com.hartmann.pixeldream.requirements.GateDecision
import com.hartmann.pixeldream.requirements.GateResult
import com.hartmann.pixeldream.requirements.RequirementReport
import com.hartmann.pixeldream.ui.theme.PixelDreamTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Main activity - handles app initialization and navigation.
 *
 * Startup is fail-safe: every initialization step is wrapped so a failing
 * service (consent, ads, Firebase) can never leave the user with a crash or a
 * black screen. The device gate runs BEFORE consent, ads and navigation;
 * blocked devices land on a dedicated screen and never reach the ad or model
 * path.
 */
class MainActivity : ComponentActivity() {
    private var adsReady by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PixelDreamTheme {
                val context = LocalContext.current
                val preferences = remember { getSharedPreferences("app_state", MODE_PRIVATE) }

                // Startup sequence: device specs -> gate -> consent -> ads ->
                // navigation. While evaluating we show a loading screen; on
                // block we show the unsupported-device screen instead of the
                // app.
                var startupGate by remember { mutableStateOf<StartupGate?>(null) }

                // Collecting specs performs blocking I/O (ActivityManager, StatFs),
                // so it runs off the main thread. A collection failure is a hard
                // block: we could not prove the device meets the requirements.
                LaunchedEffect(Unit) {
                    val specs = withContext(Dispatchers.IO) {
                        runCatching { DeviceRequirements.collectSpecs(context) }
                    }
                    startupGate = specs.fold(
                        onSuccess = { collect ->
                            val report = DeviceRequirements.evaluate(collect)
                            evaluateStartupGate(context, collect, report)
                        },
                        onFailure = {
                            StartupGate.Blocked(
                                DeviceRequirements.evaluate(
                                    DeviceSpecs(
                                        totalRamBytes = 0L,
                                        freeStorageBytes = 0L,
                                        installedModelBytes = 0L,
                                        cpuCores = 0,
                                        is64Bit = false,
                                        androidApi = 0,
                                    )
                                )
                            )
                        },
                    )
                }

                when (val gate = startupGate) {
                    is StartupGate.Blocked -> {
                        UnsupportedDeviceScreen(
                            report = gate.report,
                            onClose = { finish() },
                        )
                    }

                    is StartupGate.Proceed -> {
                        // Consent first, then ads. Both are best-effort: if
                        // they fail the app still opens.
                        ConsentManager.requestConsentIfNeeded(this@MainActivity) { canRequestAds ->
                            if (canRequestAds) {
                                MobileAds.initialize(this@MainActivity) {
                                    runOnUiThread { adsReady = true }
                                }
                            }
                        }
                        AppContent(adsReady = adsReady)
                    }

                    null -> {
                        // Loading state while specs are collected and the gate
                        // evaluated.
                        StartupLoadingScreen()
                    }
                }
            }
        }
    }

    private companion object {
        const val MODEL_CATALOG_VERSION = 3
    }
}

/**
 * Result of the startup device evaluation: either the app can proceed
 * (PASS/WARN) or it is hard-blocked with the failed checks.
 */
private sealed interface StartupGate {
    data class Proceed(val gate: GateResult) : StartupGate
    data class Blocked(val report: RequirementReport) : StartupGate
}

/**
 * Applies the device gate, including the DEBUG-only override system property
 * `debug.pixeldream.force_gate` (values: blocked | warn | off). Release
 * builds ignore the property entirely.
 *
 * A WARN (below recommended but meets minimums) keeps the app usable and is
 * surfaced as a dismissible dialog; it never blocks.
 */
private fun evaluateStartupGate(
    context: Context,
    specs: DeviceSpecs,
    report: RequirementReport,
): StartupGate {
    if (BuildConfig.DEBUG) {
        val forced = runCatching {
            System.getProperty(DEBUG_FORCE_GATE_PROPERTY)
                ?: systemPropertiesGet(DEBUG_FORCE_GATE_PROPERTY)
        }.getOrNull()
        when (forced?.lowercase()) {
            "blocked" -> return StartupGate.Blocked(report)
            "warn", "off" -> return StartupGate.Proceed(
                GateResult(GateDecision.PASS, emptyList(), emptyList())
            )
            else -> Unit // unknown or unset: evaluate for real
        }
    }

    val gate = DeviceRequirements.gateWithSpecs(specs, report)
    return when (gate.decision) {
        GateDecision.BLOCKED -> StartupGate.Blocked(report)
        else -> StartupGate.Proceed(gate)
    }
}

/**
 * Reads an Android system property via reflection, tolerating platforms that
 * hide it. Returns null when the property is unavailable.
 */
private fun systemPropertiesGet(key: String): String? = runCatching {
    val clazz = Class.forName("android.os.SystemProperties")
    val method = clazz.getMethod("get", String::class.java)
    method.invoke(null, key) as? String
}.getOrNull()

private const val DEBUG_FORCE_GATE_PROPERTY = "debug.pixeldream.force_gate"

/**
 * The app content after the gate has passed: onboarding or main navigation,
 * plus the dismissible warning for devices below recommended specs.
 */
@Composable
private fun AppContent(adsReady: Boolean) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("app_state", android.content.Context.MODE_PRIVATE) }
    var onboardingComplete by remember {
        mutableStateOf(
            preferences.getBoolean("onboarding_complete", false) &&
                preferences.getInt("model_catalog_version", 0) == 3,
        )
    }
    var showRecommendationDialog by remember { mutableStateOf(false) }
    var recommendationMessage by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        val specs = withContext(Dispatchers.IO) {
            runCatching { DeviceRequirements.collectSpecs(context) }.getOrNull()
        }
        if (specs != null) {
            val report = DeviceRequirements.evaluate(specs)
            val gate = DeviceRequirements.gateWithSpecs(specs, report)
            if (gate.decision == GateDecision.WARN && !preferences.getBoolean(
                    "recommendation_warning_dismissed", false
                )
            ) {
                recommendationMessage = gate.missedRecommendations.joinToString("; ") {
                    "${it.label}: ${it.recommended}"
                }
                showRecommendationDialog = true
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        if (onboardingComplete) {
            MainNavGraph(adsReady = adsReady)
        } else {
            OnboardingNavGraph(
                onOnboardingComplete = {
                    preferences.edit()
                        .putBoolean("onboarding_complete", true)
                        .putInt("model_catalog_version", 3)
                        .apply()
                    onboardingComplete = true
                },
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }
    }

    // Dismissible warning for devices below recommended specs (never blocks).
    if (showRecommendationDialog && recommendationMessage != null) {
        AlertDialog(
            onDismissRequest = {
                showRecommendationDialog = false
            },
            title = { Text("Your device is below recommended specs") },
            text = {
                Column {
                    Text(
                        "PixelDream runs AI image generation entirely on your phone. " +
                            "Your device meets the minimum requirements but is below the " +
                            "recommended specs, so images may take longer to generate:"
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(recommendationMessage ?: "")
                }
            },
            confirmButton = {
                TextButton(onClick = { showRecommendationDialog = false }) {
                    Text("Got it")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        preferences.edit()
                            .putBoolean("recommendation_warning_dismissed", true)
                            .apply()
                        showRecommendationDialog = false
                    }
                ) {
                    Text("Don't show again")
                }
            },
        )
    }
}

/**
 * Loading screen shown while device specs are collected and the gate is
 * evaluated. Never blocks on the main thread.
 */
@Composable
fun StartupLoadingScreen() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(48.dp)
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Checking your device...",
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
}

/**
 * Hard-block screen for devices that cannot run PixelDream. Full-screen,
 * no dismiss path: the only ways out are closing the app or copying the
 * device info for support.
 */
@Composable
fun UnsupportedDeviceScreen(
    report: RequirementReport,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                modifier = Modifier.size(64.dp),
                tint = MaterialTheme.colorScheme.error
            )

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Device not supported",
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "PixelDream requires a device with at least 6 GB RAM, 8 CPU cores, " +
                    "64-bit ARM support, 5 GB free storage, and Android 10 or higher. " +
                    "Your device does not meet these requirements.",
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Show what failed
            if (report.checks.isNotEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Issues found:",
                        style = MaterialTheme.typography.titleMedium
                    )

                    report.checks.forEach { check ->
                        if (!check.passed) {
                            RowCheck(
                                label = check.label,
                                required = check.required,
                                actual = check.actual,
                                passed = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // Actions
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Close app")
                }

                OutlinedButton(
                    onClick = {
                        val info = buildDeviceInfoForSupport(context)
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE)
                            as android.content.ClipboardManager
                        clipboard.setPrimaryClip(
                            android.content.ClipData.newPlainText("Device info", info)
                        )
                        copied = true
                        scope.launch {
                            kotlinx.coroutines.delay(2000)
                            copied = false
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (copied) "Copied!" else "Copy device info")
                }
            }
        }
    }
}

/**
 * Simple row for showing check status.
 */
@Composable
fun RowCheck(
    label: String,
    required: String,
    actual: String,
    passed: Boolean
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f)
            )
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = null,
                tint = if (passed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
        }
        Text(
            text = "Required: $required | Your device: $actual",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Builds a plain-text device info summary for support when a device is blocked.
 */
private fun buildDeviceInfoForSupport(context: Context): String {
    return runCatching {
        val specs = DeviceRequirements.collectSpecs(context)
        buildString {
            appendLine("PixelDream device info")
            appendLine("Model: ${android.os.Build.MODEL}")
            appendLine("Android: ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})")
            appendLine("RAM: ${DeviceRequirements.formatBytes(specs.totalRamBytes)}")
            appendLine("Free storage: ${DeviceRequirements.formatBytes(specs.freeStorageBytes)}")
            appendLine("CPU cores: ${specs.cpuCores}")
            appendLine("App version: ${getVersionNameCompat(context)}")
        }
    }.getOrElse { "Unable to collect device info" }
}

/**
 * Returns the app version name from the package manager.
 */
private fun getVersionNameCompat(context: Context): String {
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")
}
