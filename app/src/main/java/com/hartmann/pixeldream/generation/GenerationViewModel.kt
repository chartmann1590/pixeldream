package com.hartmann.pixeldream.generation

import android.app.Activity
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hartmann.pixeldream.analytics.Analytics
import com.hartmann.pixeldream.billing.BillingRepository
import com.hartmann.pixeldream.data.generation.GenerationEntity
import com.hartmann.pixeldream.gallery.ReportedPrompts
import com.hartmann.pixeldream.data.generation.RoomGenerationRepository
import com.hartmann.pixeldream.model.DeviceTier
import com.hartmann.pixeldream.model.DeviceTierDetector
import com.hartmann.pixeldream.model.ModelDescriptor
import com.hartmann.pixeldream.model.ModelKind
import com.hartmann.pixeldream.model.ModelRepository
import com.hartmann.pixeldream.model.ModelSessionManager
import com.hartmann.pixeldream.model.ModelStorage
import com.hartmann.pixeldream.model.PromptRefusedException
import com.hartmann.pixeldream.model.SafetyResult
import com.hartmann.pixeldream.model.UnsafeImageException
import com.hartmann.pixeldream.model.safety.SafetyRateLimiter
import com.hartmann.pixeldream.review.ReviewPrompter
import com.hartmann.pixeldream.settings.GenerationDefaults
import com.hartmann.pixeldream.settings.GenerationPreferences
import com.google.firebase.Firebase
import com.google.firebase.crashlytics.crashlytics
import com.google.firebase.perf.performance
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val GENERATIONS_PER_AD = 3

enum class GenerationStage {
    IDLE, CHECKING_PROMPT, ENHANCING, LOADING_MODEL, GENERATING, SUCCESS, BLOCKED, ERROR,
}

data class GenerationUiState(
    val rawPrompt: String = "",
    val enhancedPrompt: String? = null,
    val stage: GenerationStage = GenerationStage.IDLE,
    val message: String? = null,
    val progressStep: Int = 0,
    val progressTotal: Int = 0,
    val imagePath: String? = null,
    val shouldShowAd: Boolean = false,
)

class GenerationViewModel(application: Application) : AndroidViewModel(application) {
    fun maybeRequestReview(activity: Activity) {
        viewModelScope.launch { ReviewPrompter.maybeRequestReview(activity) }
    }

    private val modelRepository = ModelRepository(application)
    private val sessionManager = ModelSessionManager(application, ModelStorage(application))
    private val generationRepository = RoomGenerationRepository(application)
    private val entitlementRepository = BillingRepository(application)
    private var generationsSinceLastAd = 0

    val isAdFree: StateFlow<Boolean> = entitlementRepository.isAdFree
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    private val _uiState = MutableStateFlow(GenerationUiState())
    val uiState: StateFlow<GenerationUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch { entitlementRepository.refreshEntitlement() }
    }

    fun adShown() {
        _uiState.value = _uiState.value.copy(shouldShowAd = false)
    }

    fun updatePrompt(text: String) {
        _uiState.value = _uiState.value.copy(rawPrompt = text, message = null)
    }

    fun generate() {
        val prompt = _uiState.value.rawPrompt.trim()
        if (prompt.isEmpty() || isBusy(_uiState.value.stage)) return
        Analytics.promptSubmitted()

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                stage = GenerationStage.CHECKING_PROMPT,
                message = null,
                imagePath = null,
                progressStep = 0,
                progressTotal = 0,
            )
            val wait = safetyLimiter.remaining(readLimiterState(), System.currentTimeMillis())
            if (wait > 0) {
                _uiState.value = _uiState.value.copy(
                    stage = GenerationStage.BLOCKED,
                    message = "Several ideas were blocked in a row, so PixelDream is paused for " +
                        "${minutesText(wait)}. Please try something different after that.",
                )
                return@launch
            }
            if (!allow(prompt)) return@launch

            val defaults = clampForDeviceTier(GenerationPreferences.read(getApplication()))
            val gemma = findDescriptor(ModelKind.GEMMA_PROMPT_ENHANCER)
            val diffusion = findDescriptor(ModelKind.DIFFUSION_IMAGE_GENERATOR)
            // Gemma is always needed: it runs the AI safety check even when enhancement is off.
            if (diffusion == null || gemma == null) {
                fail("model_not_ready", "A required model is missing. Open Settings to download it.")
                return@launch
            }
            if (!allowByAi(gemma, prompt)) return@launch

            val enhanced = if (defaults.enhancePrompts) {
                _uiState.value = _uiState.value.copy(stage = GenerationStage.ENHANCING)
                val started = android.os.SystemClock.elapsedRealtime()
                val trace = Firebase.performance.newTrace("gemma_prompt_enhancement").apply { start() }
                val result = try {
                    sessionManager.enhancePrompt(gemma, prompt)
                } finally {
                    trace.stop()
                }
                result.getOrElse {
                    if (it is PromptRefusedException) {
                        block("ai_enhancer")
                    } else {
                        fail("enhance_failed", it.message ?: "Couldn't enhance that prompt.", it)
                    }
                    return@launch
                }.also { Analytics.promptEnhanced(android.os.SystemClock.elapsedRealtime() - started) }
            } else {
                prompt
            }
            if (enhanced != prompt && (!allowEnhanced(enhanced) || !allowByAi(gemma, enhanced))) return@launch

            _uiState.value = _uiState.value.copy(
                stage = GenerationStage.LOADING_MODEL,
                enhancedPrompt = enhanced,
                message = "Loading Stable Diffusion into memory…",
            )
            Analytics.generationStarted()
            val started = android.os.SystemClock.elapsedRealtime()
            val seed = System.currentTimeMillis()
            val trace = Firebase.performance.newTrace("offline_image_generation").apply {
                putAttribute("model_version", diffusion.version.take(100))
                putAttribute("image_size", defaults.imageSize.toString())
                putAttribute("device_tier", DeviceTierDetector.tierFor(getApplication()).name)
                putMetric("diffusion_steps", defaults.steps.toLong())
                start()
            }
            val result = try {
                sessionManager.generateImage(
                    descriptor = diffusion,
                    prompt = enhanced,
                    width = defaults.imageSize,
                    height = defaults.imageSize,
                    steps = defaults.steps,
                    cfgScale = defaults.cfgScale,
                    seed = seed,
                ) { step, total ->
                    _uiState.value = _uiState.value.copy(
                        stage = GenerationStage.GENERATING,
                        progressStep = step,
                        progressTotal = total,
                        message = "Generating entirely on this phone…",
                    )
                }
            } finally {
                trace.stop()
            }
            val file = result.getOrElse {
                if (it is UnsafeImageException) {
                    block("image_check")
                } else {
                    fail("diffusion_failed", it.message ?: "Image generation failed.", it)
                }
                return@launch
            }
            generationRepository.save(
                GenerationEntity(
                    id = UUID.randomUUID().toString(),
                    originalPrompt = prompt,
                    enhancedPrompt = enhanced,
                    imageFilePath = file.absolutePath,
                    thumbnailPath = null,
                    createdAt = System.currentTimeMillis(),
                    modelVersion = diffusion.version,
                ),
            )
            Analytics.generationSucceeded(android.os.SystemClock.elapsedRealtime() - started, diffusion.version)
            _uiState.value = _uiState.value.copy(
                stage = GenerationStage.SUCCESS,
                imagePath = file.absolutePath,
                message = "Created offline and saved to your private gallery.",
                shouldShowAd = maybeCountTowardAd(),
            )
        }
    }

    private fun allow(prompt: String): Boolean {
        if (ReportedPrompts.contains(getApplication(), prompt)) {
            block("reported")
            return false
        }
        return allowByFilter(prompt)
    }

    private fun allowEnhanced(prompt: String): Boolean {
        if (ReportedPrompts.contains(getApplication(), prompt)) {
            block("reported")
            return false
        }
        return when (val check = sessionManager.checkEnhancedSafety(prompt)) {
            is SafetyResult.Blocked -> {
                block(check.category)
                false
            }
            SafetyResult.Allowed -> true
        }
    }

    private fun allowByFilter(prompt: String): Boolean = when (val check = sessionManager.checkSafety(prompt)) {
        is SafetyResult.Blocked -> {
            block(check.category)
            false
        }
        SafetyResult.Allowed -> true
    }

    private suspend fun allowByAi(gemma: ModelDescriptor, prompt: String): Boolean {
        if (sessionManager.isPromptSafeByGemma(gemma, prompt)) return true
        block("ai_check")
        return false
    }

    /** Shows why a prompt or picture was stopped and counts it toward the cooldown. */
    private fun block(category: String) {
        Analytics.promptBlockedByFilter(category)
        val now = System.currentTimeMillis()
        writeLimiterState(safetyLimiter.recordBlock(readLimiterState(), now))
        _uiState.value = _uiState.value.copy(
            stage = GenerationStage.BLOCKED,
            message = blockedMessage(category),
        )
    }

    private fun blockedMessage(category: String): String = when (category) {
        "too_long" -> "That description is too long. Please keep it under 300 characters."
        "unsupported_language" -> "PixelDream only understands prompts written in English. Please try again in English."
        "image_check" -> "PixelDream's safety check stopped this picture, so it wasn't shown or saved. Try a different idea."
        "sexual" -> "PixelDream doesn't make nude, sexual or suggestive images. Try a different idea."
        "minors" -> "PixelDream doesn't make this kind of image of children. Try a different idea."
        "violence", "weapons" -> "PixelDream doesn't make violent or gory images. Try a different idea."
        "self_harm" -> "PixelDream can't make this image. If you're going through a hard time, please reach out to someone you trust or a local crisis line."
        "hate", "harassment" -> "PixelDream doesn't make hateful or hurtful images. Try a different idea."
        "real_people" -> "PixelDream doesn't make images of real or famous people. Try a different idea."
        "reported" -> "You reported a picture from this idea, so PixelDream won't make it again."
        else -> "This idea can't be generated under PixelDream's content rules. Try a different idea."
    }

    private val safetyLimiter = SafetyRateLimiter()
    private val safetyPrefs by lazy {
        getApplication<Application>().getSharedPreferences("safety_limits", android.content.Context.MODE_PRIVATE)
    }

    private fun readLimiterState(): SafetyRateLimiter.State {
        val state = SafetyRateLimiter.State(
            recentBlocks = safetyPrefs.getString("recent", "").orEmpty()
                .split(',').mapNotNull { it.toLongOrNull() },
            cooldownUntil = safetyPrefs.getLong("cooldown_until", 0L),
            strikes = safetyPrefs.getInt("strikes", 0),
        )
        return safetyLimiter.forgive(state, System.currentTimeMillis())
    }

    private fun writeLimiterState(state: SafetyRateLimiter.State) {
        safetyPrefs.edit()
            .putString("recent", state.recentBlocks.joinToString(","))
            .putLong("cooldown_until", state.cooldownUntil)
            .putInt("strikes", state.strikes)
            .apply()
    }

    private fun minutesText(millis: Long): String {
        val minutes = ((millis + 59_999) / 60_000).coerceAtLeast(1)
        return if (minutes >= 120) "${minutes / 60} hours" else if (minutes == 1L) "1 minute" else "$minutes minutes"
    }

    private fun fail(type: String, message: String, throwable: Throwable? = null) {
        Analytics.generationFailed(type)
        Firebase.crashlytics.setCustomKey("generation_error_type", type)
        Firebase.crashlytics.log(message)
        throwable?.let(Firebase.crashlytics::recordException)
        _uiState.value = _uiState.value.copy(stage = GenerationStage.ERROR, message = message)
    }

    private fun isBusy(stage: GenerationStage) = stage in setOf(
        GenerationStage.CHECKING_PROMPT,
        GenerationStage.ENHANCING,
        GenerationStage.LOADING_MODEL,
        GenerationStage.GENERATING,
    )

    private fun maybeCountTowardAd(): Boolean {
        if (isAdFree.value) return false
        generationsSinceLastAd++
        if (generationsSinceLastAd >= GENERATIONS_PER_AD) {
            generationsSinceLastAd = 0
            return true
        }
        return false
    }

    private suspend fun findDescriptor(kind: ModelKind): ModelDescriptor? =
        modelRepository.fetchManifest().firstOrNull { it.kind == kind && modelRepository.isReady(it) }

    /**
     * Native Stable Diffusion inference (stable-diffusion.cpp via JNI) has been observed to
     * crash natively (SIGSEGV/SIGABRT) rather than throw a catchable OOM on memory-constrained
     * devices when asked for the largest image size / step count, so the device tier is
     * enforced here, not just shown during onboarding.
     *
     * Stable Diffusion 1.5 is a 512 px model: below 384 px it paints smeared colour blobs
     * instead of a picture, which is what the old 256 px default produced on every phone.
     * LOW-tier phones therefore get 384 px (coherent, and roughly half the memory of 512)
     * with fewer steps; only the UNSUPPORTED tier, which onboarding already blocks, is held
     * at 256 px so a run cannot take the process down.
     */
    private fun clampForDeviceTier(defaults: GenerationDefaults): GenerationDefaults {
        val tier = DeviceTierDetector.tierFor(getApplication())
        return when (tier) {
            DeviceTier.RECOMMENDED -> defaults
            DeviceTier.LOW -> defaults.copy(
                imageSize = defaults.imageSize.coerceAtMost(384),
                steps = defaults.steps.coerceIn(12, 20),
            )
            DeviceTier.UNSUPPORTED -> defaults.copy(
                imageSize = 256,
                steps = defaults.steps.coerceAtMost(12),
            )
        }
    }

    override fun onCleared() {
        sessionManager.releaseImmediate()
    }
}
