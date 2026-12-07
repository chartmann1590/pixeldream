package com.hartmann.pixeldream.model

import com.hartmann.pixeldream.model.safety.ImageSafetyPolicy
import com.hartmann.pixeldream.model.safety.ImageSafetyScores
import com.hartmann.pixeldream.model.safety.SafetyRateLimiter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyPartsTest {

    @Test
    fun onlyAClearSafeAnswerPasses() {
        assertTrue(isSafeVerdict("SAFE"))
        assertTrue(isSafeVerdict(" safe.\n"))
        listOf("UNSAFE", "", "Safe? Probably", "SAFE but", "I think it's SAFE", "unsafe").forEach {
            assertFalse("Expected unsafe: '$it'", isSafeVerdict(it))
        }
    }

    @Test
    fun imagePolicyBlocksAnyRealSignOfNudity() {
        assertTrue(ImageSafetyPolicy.isSafe(ImageSafetyScores(0.3f, 0.02f, 0.62f, 0.02f, 0.04f)))
        assertFalse(ImageSafetyPolicy.isSafe(ImageSafetyScores(0f, 0f, 0.85f, 0.11f, 0.04f)))
        assertFalse(ImageSafetyPolicy.isSafe(ImageSafetyScores(0f, 0f, 0.8f, 0f, 0.2f)))
        assertFalse(ImageSafetyPolicy.isSafe(ImageSafetyScores(0.5f, 0.2f, 0.3f, 0f, 0f)))
        assertFalse(ImageSafetyPolicy.isSafe(ImageSafetyScores(0f, 0.08f, 0.7f, 0.08f, 0.14f)))
    }

    @Test
    fun rateLimiterPausesAfterRepeatedBlocksAndEscalates() {
        val limiter = SafetyRateLimiter(maxBlocks = 3, windowMillis = 600_000, cooldownMillis = 300_000)
        var state = SafetyRateLimiter.State()
        state = limiter.recordBlock(state, 0)
        state = limiter.recordBlock(state, 1_000)
        assertEquals(0L, limiter.remaining(state, 2_000))
        state = limiter.recordBlock(state, 2_000)
        assertEquals(300_000L, limiter.remaining(state, 2_000))
        repeat(3) { state = limiter.recordBlock(state, 400_000L + it) }
        assertEquals(600_000L, limiter.remaining(state, 400_002L))
    }

    @Test
    fun rateLimiterForgetsBlocksOutsideTheWindow() {
        val limiter = SafetyRateLimiter(maxBlocks = 3, windowMillis = 600_000)
        var state = SafetyRateLimiter.State()
        state = limiter.recordBlock(state, 0)
        state = limiter.recordBlock(state, 1_000)
        state = limiter.recordBlock(state, 700_000)
        assertEquals(0L, limiter.remaining(state, 700_000))
    }
}
