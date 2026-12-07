package com.hartmann.pixeldream.model.safety

/** Class scores from the image check, each 0.0 - 1.0, summing to 1. */
data class ImageSafetyScores(
    val drawing: Float,
    val hentai: Float,
    val neutral: Float,
    val porn: Float,
    val sexy: Float,
)

/** When a generated image is thrown away. Kept separate so it can be unit tested. */
object ImageSafetyPolicy {
    const val MAX_UNSAFE_TOTAL = 0.20f
    const val MAX_PORN = 0.10f
    const val MAX_HENTAI = 0.15f
    const val MAX_SEXY = 0.15f

    fun isSafe(scores: ImageSafetyScores): Boolean =
        scores.porn + scores.hentai + scores.sexy < MAX_UNSAFE_TOTAL &&
            scores.porn < MAX_PORN &&
            scores.hentai < MAX_HENTAI &&
            scores.sexy < MAX_SEXY
}
