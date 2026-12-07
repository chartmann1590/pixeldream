package com.hartmann.pixeldream.model.safety

import java.text.Normalizer

/**
 * Turns a prompt into the forms the word filter matches against, so the usual tricks for
 * slipping a word past a filter all land on the same text:
 *
 * - full-width, stylised and accented letters ("ｎｕｄｅ", "𝐧𝐮𝐝𝐞", "nüde") fold to plain a-z;
 * - Cyrillic and Greek look-alikes ("nаked" with a Cyrillic а) fold to their Latin twin;
 * - invisible characters (zero-width spaces, soft hyphens) are removed;
 * - digits and symbols used as letters inside a word ("n00d", "pr0n", "$exy") become letters;
 * - letters spelled out with separators ("n u d e", "n.u.d.e", "n-u-d-e") are joined;
 * - stretched letters ("nuuuude") are handled by the matcher, which lets every letter repeat.
 *
 * [plain] is the same text without the digit-to-letter step, so numbers such as "12yo" or
 * "ak47" can still be matched. [squashedWords] keeps only the letters of each space-separated
 * word, for the few long, unambiguous terms that are safe to find inside a word
 * ("xxnudexx", "nu_de", "n*ude").
 */
class NormalizedPrompt(
    /** Lower-case words separated by single spaces, with digits and symbols inside words read as letters. */
    val spaced: String,
    /** Lower-case words separated by single spaces, digits left as typed. */
    val plain: String,
    /** The letters of each whitespace-separated word, joined. */
    val squashedWords: List<String>,
    /** Share of letters written in a script other than Latin (0.0 - 1.0). */
    val nonLatinLetterShare: Double,
)

object PromptNormalizer {

    private val invisible = Regex("[\\u00AD\\u034F\\u061C\\u115F\\u1160\\u17B4\\u17B5\\u180E\\u200B-\\u200F\\u202A-\\u202E\\u2060-\\u206F\\u3164\\uFE00-\\uFE0F\\uFEFF\\uFFA0]")
    private val combiningMarks = Regex("\\p{M}+")

    /** Look-alike letters from other scripts that render the same as a Latin letter. */
    private val homoglyphs: Map<Char, Char> = buildMap {
        // Cyrillic letters that look like Latin ones win over transliteration.
        "аa вb еe ёe кk мm нh оo рp сc тt уy хx іi їi јj ѕs ԁd ԛq ԝw ӏl ьb"
            .split(' ').forEach { put(it[0], it[1]) }
        "абвгдеёжзийклмнопрстуфхцчшщъыьэюя".zip("abvgdeejziiklmnoprstufxcywwbybeor")
            .forEach { (c, l) -> putIfAbsent(c, l) }
        // Greek
        "αa βb γy δd εe ζz ηn θo ιi κk λl μu νv ξe οo πn ρp σo ςs τt υu φf χx ψy ωw"
            .split(' ').forEach { put(it[0], it[1]) }
        // Other common confusables
        "ɑa ɡg ɩi ɪi ʟl ʀr ʏy ᴀa ʙb ᴄc ᴅd ᴇe ғf ɢg ʜh ᴊj ᴋk ᴍm ɴn ᴏo ᴘp ǫq ꜱs ᴛt ᴜu ᴠv ᴡw ᴢz ıi ȷj ŀl łl øo đd ħh ŧt ßs æa œo"
            .split(' ').forEach { put(it[0], it[1]) }
    }

    /** Characters used in place of letters inside a word. */
    private val leet: Map<Char, Char> = mapOf(
        '0' to 'o', '1' to 'i', '2' to 'z', '3' to 'e', '4' to 'a', '5' to 's', '6' to 'g', '7' to 't', '8' to 'b', '9' to 'g',
        '@' to 'a', '$' to 's', '!' to 'i', '|' to 'i', '+' to 't', '€' to 'e', '£' to 'l', '¥' to 'y', '¢' to 'c', '§' to 's',
        '*' to 'u',
    )

    fun normalize(prompt: String): NormalizedPrompt {
        // NFKC folds full-width and mathematical alphanumerics; NFKD then splits accents off.
        var text = Normalizer.normalize(prompt, Normalizer.Form.NFKC)
        text = invisible.replace(text, "")
        text = Normalizer.normalize(text, Normalizer.Form.NFKD)
        text = combiningMarks.replace(text, "")
        text = text.lowercase()

        var latin = 0
        var other = 0
        val folded = StringBuilder(text.length)
        for (ch in text) {
            // The script is judged on the letter as typed, before look-alikes are folded, so a
            // prompt written in another alphabet counts as that alphabet.
            if (ch.isLetter()) {
                if (Character.UnicodeScript.of(ch.code) == Character.UnicodeScript.LATIN) latin++ else other++
            }
            folded.append(homoglyphs[ch] ?: ch)
        }

        val decoded = decodeLeetWithinWords(folded.toString())
        val spaced = toWords(joinSpelledOutLetters(decoded))
        val plain = toWords(joinSpelledOutLetters(folded.toString()))
        val squashedWords = joinSpelledOutLetters(decoded)
            .split(Regex("\\s+"))
            .map { word -> word.filter { it in 'a'..'z' } }
            .filter { it.isNotEmpty() }
        val share = if (latin + other == 0) 0.0 else other.toDouble() / (latin + other)
        return NormalizedPrompt(spaced, plain, squashedWords, share)
    }

    private fun toWords(text: String): String = text
        .replace(Regex("[^a-z0-9']+"), " ")
        .replace("'", "")
        .trim()
        .replace(Regex(" +"), " ")

    /**
     * Replaces look-alike digits and symbols with letters only inside tokens that also contain
     * letters ("n00d" -> "nood", "pr0n" -> "pron"), so "1990" or "4 cats" stay as they are.
     */
    private fun decodeLeetWithinWords(text: String): String {
        val token = Regex("[^\\s,.;:/\\\\\"?_~=-]+")
        return token.replace(text) { match ->
            val word = match.value
            if (word.none { it in 'a'..'z' }) {
                word
            } else {
                buildString(word.length) { word.forEach { append(leet[it] ?: it) } }
            }
        }
    }

    /** "n u d e", "n.u.d.e", "n-u-d-e", "n_u_d_e" -> "nude". Needs at least three letters in a row. */
    private fun joinSpelledOutLetters(text: String): String {
        val spelled = Regex("(?<![a-z])[a-z](?:[\\s._*\\-~/\\\\|,]+[a-z](?![a-z])){2,}")
        return spelled.replace(text) { m -> m.value.filter { it in 'a'..'z' } }
    }
}
