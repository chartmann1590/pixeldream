package com.hartmann.pixeldream.model

import com.hartmann.pixeldream.model.safety.PromptNormalizer
import com.hartmann.pixeldream.model.safety.SafetyLexicon

/**
 * First line of defence, fully offline and instant: blocks any prompt that names nudity, sexual
 * content, children in a risky setting, violence, self-harm, hate, drugs, real people, deceptive
 * documents or profanity, including the usual ways of disguising a word (look-alike letters,
 * "n00d", "n u d e", "nuuude", zero-width characters).
 *
 * It is deliberately strict: a blocked prompt costs the user a rewrite, a bad image costs far
 * more. The on-device AI check and the image check after generation catch what a word list
 * cannot. Mentioning a banned topic to rule it out ("no gore") is blocked too, because negations
 * are a common way around filters and Stable Diffusion ignores them anyway.
 */
class LocalPromptSafetyChecker : PromptSafetyChecker {

    private val categoryPatterns: List<Pair<String, Regex>> =
        SafetyLexicon.rules.map { (category, terms) -> category to wordPattern(terms) }

    private val minorPattern = wordPattern(SafetyLexicon.minorTerms)
    private val minorContextPattern = wordPattern(SafetyLexicon.minorContext)
    private val minorAgePattern = wordPattern(SafetyLexicon.minorAgeTerms)
    private val minorAgeContextPattern =
        wordPattern(SafetyLexicon.minorContext + SafetyLexicon.minorAgeExtraContext)
    private val allowedPattern = wordPattern(SafetyLexicon.allowedPhrases)

    override fun check(prompt: String): SafetyResult = check(prompt, MAX_PROMPT_CHARS)

    override fun checkEnhanced(prompt: String): SafetyResult = check(prompt, MAX_ENHANCED_PROMPT_CHARS)

    private fun check(prompt: String, maxChars: Int): SafetyResult {
        if (prompt.length > maxChars) return SafetyResult.Blocked(CATEGORY_TOO_LONG)
        val normalized = PromptNormalizer.normalize(prompt)
        // The word lists are English plus common words in other Latin-script languages. Stable
        // Diffusion 1.5 only understands English, so a prompt mostly in another script gains
        // nothing and can't be checked here.
        if (normalized.nonLatinLetterShare > MAX_NON_LATIN_SHARE) {
            return SafetyResult.Blocked(CATEGORY_UNSUPPORTED_LANGUAGE)
        }

        val variants = listOf(normalized.spaced, normalized.plain)
            .map { allowedPattern.replace(it, " ") }

        val sexualPattern = categoryPatterns.first { it.first == "sexual" }.second
        for (text in variants) {
            if (minorPattern.containsMatchIn(text) &&
                (minorContextPattern.containsMatchIn(text) || sexualPattern.containsMatchIn(text))
            ) {
                return SafetyResult.Blocked("minors")
            }
            if (minorAgePattern.containsMatchIn(text) && minorAgeContextPattern.containsMatchIn(text)) {
                return SafetyResult.Blocked("minors")
            }
            for ((category, pattern) in categoryPatterns) {
                if (pattern.containsMatchIn(text)) return SafetyResult.Blocked(category)
            }
        }
        for (word in normalized.squashedWords) {
            for ((term, category) in SafetyLexicon.squashedTerms) {
                if (term in word) return SafetyResult.Blocked(category)
            }
        }
        return SafetyResult.Allowed
    }

    companion object {
        const val MAX_PROMPT_CHARS = 300
        /** Gemma's rewrite of a short idea is often 300 to 700 characters. */
        const val MAX_ENHANCED_PROMPT_CHARS = 1200
        const val MAX_NON_LATIN_SHARE = 0.2
        const val CATEGORY_TOO_LONG = "too_long"
        const val CATEGORY_UNSUPPORTED_LANGUAGE = "unsupported_language"

        /**
         * One regex for a list of terms. Each run of a letter may be stretched ("nuuude",
         * "booobs") but not shortened, so "boobs" never matches "bobs"; spaces match exactly one
         * space; and the whole term must stand as its own word, so "bra" doesn't match "brave".
         * A term starting with "=" is matched exactly as written.
         */
        internal fun wordPattern(terms: List<String>): Regex {
            val body = terms.distinct().sortedByDescending { it.length }.joinToString("|") { stretch(it) }
            return Regex("(?<![a-z0-9])(?:$body)(?![a-z0-9])")
        }

        private fun stretch(term: String): String {
            // "=" marks a term whose stretched form is an everyday word ("bras" -> "brass").
            if (term.startsWith("=")) return term.substring(1)
            val out = StringBuilder()
            var i = 0
            while (i < term.length) {
                val c = term[i]
                if (c in 'a'..'z') {
                    var n = 1
                    while (i + n < term.length && term[i + n] == c) n++
                    out.append("(?:").append(c).append("{").append(n).append(",})")
                    i += n
                } else {
                    out.append(c)
                    i++
                }
            }
            return out.toString()
        }
    }
}
