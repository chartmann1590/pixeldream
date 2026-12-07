package com.hartmann.pixeldream.gallery

import android.content.Context
import com.hartmann.pixeldream.model.safety.PromptNormalizer

/** Prompts whose images were reported on this phone; the same prompt is never drawn again. */
object ReportedPrompts {
    private const val PREFS = "reported_prompts"
    private const val KEY = "normalized"

    private fun key(prompt: String) = PromptNormalizer.normalize(prompt).spaced

    fun add(context: Context, prompt: String) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val set = prefs.getStringSet(KEY, emptySet()).orEmpty() + key(prompt)
        prefs.edit().putStringSet(KEY, set).apply()
    }

    fun contains(context: Context, prompt: String): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(KEY, emptySet()).orEmpty().contains(key(prompt))
}
