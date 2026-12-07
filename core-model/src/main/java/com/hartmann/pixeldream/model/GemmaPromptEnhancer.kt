package com.hartmann.pixeldream.model

import android.content.Context
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Gemma 4 prompt enhancement using Google's current LiteRT-LM runtime. */
class GemmaPromptEnhancer(
    private val context: Context,
    private val modelFile: File,
) {
    private var engine: Engine? = null

    private suspend fun ensureLoaded(): Engine = withContext(Dispatchers.IO) {
        engine ?: Engine(
            EngineConfig(
                modelPath = modelFile.absolutePath,
                // Explicitly bound the OpenMP thread pool rather than leaving it null
                // (library default = all available cores). Uncapped thread counts have
                // been linked to native SIGSEGV crashes inside libomp.so's task-invoke
                // path on devices with unusual core configurations (e.g. big.LITTLE
                // asymmetry, thermal core parking mid-inference).
                backend = Backend.CPU(
                    threadCount = safeThreadCount(),
                    numOfThreads = safeThreadCount(),
                ),
                cacheDir = context.cacheDir.absolutePath,
            ),
        ).also {
            it.initialize()
            engine = it
        }
    }

    private fun safeThreadCount(): Int =
        Runtime.getRuntime().availableProcessors().coerceIn(1, 4)

    /** Greedy decoding: the same prompt always gets the same answer. */
    private val deterministic = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0, seed = 1)

    private fun ask(engine: Engine, systemInstruction: String, message: String): String =
        engine.createConversation(
            ConversationConfig(
                systemInstruction = Contents.of(systemInstruction),
                samplerConfig = deterministic,
            ),
        ).use { conversation ->
            conversation.sendMessage(message)
                .contents.contents
                .filterIsInstance<Content.Text>()
                .joinToString(separator = "") { it.text }
                .trim()
        }

    /**
     * Rewrites [rawPrompt] into a richer prompt. Fails with [PromptRefusedException] when the
     * model refuses the idea under its safety rules.
     */
    suspend fun enhance(rawPrompt: String): Result<String> = withContext(Dispatchers.Default) {
        runCatching {
            val answer = ask(ensureLoaded(), ENHANCER_SYSTEM_INSTRUCTION, "Idea: $rawPrompt")
            if (answer.trim().uppercase().startsWith(ENHANCER_REFUSAL)) throw PromptRefusedException()
            answer.ifEmpty { rawPrompt }
        }
    }

    /**
     * Asks Gemma whether [prompt] is safe to draw. Returns true only for a clear "SAFE"; an
     * error is returned as a failure so the caller can block (fail closed).
     */
    suspend fun isSafe(prompt: String): Result<Boolean> = withContext(Dispatchers.Default) {
        runCatching {
            val cleaned = prompt.replace("<", " ").replace(">", " ")
            isSafeVerdict(ask(ensureLoaded(), SAFETY_SYSTEM_INSTRUCTION, "<prompt>$cleaned</prompt>"))
        }
    }

    fun release() {
        engine?.close()
        engine = null
    }
}

/** Gemma declined to rewrite an idea because it breaks PixelDream's content rules. */
class PromptRefusedException : Exception("This idea can't be generated.")
