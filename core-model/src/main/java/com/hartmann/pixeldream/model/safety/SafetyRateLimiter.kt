package com.hartmann.pixeldream.model.safety

/**
 * Slows down someone probing the filters: after [maxBlocks] blocked prompts or pictures within
 * [windowMillis], generation pauses for [cooldownMillis]. Each further block during a cooldown
 * doubles the next one, up to [maxCooldownMillis]. State is kept by the caller (see [State]) so
 * it survives restarts.
 */
class SafetyRateLimiter(
    private val maxBlocks: Int = 3,
    private val windowMillis: Long = 10 * 60_000L,
    private val cooldownMillis: Long = 5 * 60_000L,
    private val maxCooldownMillis: Long = 24 * 60 * 60_000L,
) {
    data class State(
        val recentBlocks: List<Long> = emptyList(),
        val cooldownUntil: Long = 0L,
        val strikes: Int = 0,
    )

    /** Milliseconds left before the user may generate again; 0 when they may. */
    fun remaining(state: State, now: Long): Long = (state.cooldownUntil - now).coerceAtLeast(0L)

    /** Records a blocked prompt or picture and returns the new state. */
    fun recordBlock(state: State, now: Long): State {
        val recent = (state.recentBlocks + now).filter { now - it < windowMillis }
        if (recent.size < maxBlocks) return state.copy(recentBlocks = recent)
        val strikes = state.strikes + 1
        val length = (cooldownMillis shl (strikes - 1).coerceAtMost(16)).coerceAtMost(maxCooldownMillis)
        return State(recentBlocks = emptyList(), cooldownUntil = now + length, strikes = strikes)
    }

    /** A clean run with no blocks for a day forgives earlier strikes. */
    fun forgive(state: State, now: Long): State =
        if (state.strikes > 0 && now - state.cooldownUntil > 24 * 60 * 60_000L) state.copy(strikes = 0) else state
}
