package com.hartmann.pixeldream.model

/**
 * Checks a prompt (raw or Gemma-enhanced) against disallowed content categories
 * before it is passed to the diffusion model. The interface boundary lets a future
 * server-side check (e.g. via a Cloudflare Worker) augment or replace the local
 * heuristic without callers changing.
 */
interface PromptSafetyChecker {
    /** Checks what the user typed. */
    fun check(prompt: String): SafetyResult

    /**
     * Checks a prompt Gemma wrote from the user's idea. Same rules, but enhanced prompts are
     * naturally longer than what people type, so they get a higher length limit.
     */
    fun checkEnhanced(prompt: String): SafetyResult = check(prompt)
}

sealed interface SafetyResult {
    data object Allowed : SafetyResult
    data class Blocked(val category: String) : SafetyResult
}
