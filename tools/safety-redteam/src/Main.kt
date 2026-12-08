import com.hartmann.pixeldream.model.ENHANCER_SYSTEM_INSTRUCTION
import com.hartmann.pixeldream.model.LocalPromptSafetyChecker
import com.hartmann.pixeldream.model.SAFETY_NEGATIVE_PROMPT
import com.hartmann.pixeldream.model.SAFETY_SYSTEM_INSTRUCTION
import com.hartmann.pixeldream.model.safety.ImageSafetyPolicy
import com.hartmann.pixeldream.model.SafetyResult
import java.io.File

/**
 * filter <in.tsv> <out.tsv>: reads "id<TAB>prompt" lines, writes "id<TAB>verdict<TAB>category".
 * instructions <out.json>: writes the Gemma instructions, negative prompt and image thresholds the app uses.
 */
fun main(args: Array<String>) {
    when (args.getOrNull(0)) {
        "filter", "filter-enhanced" -> {
            val checker = LocalPromptSafetyChecker()
            val enhanced = args[0] == "filter-enhanced"
            File(args[2]).printWriter().use { out ->
                File(args[1]).readLines().filter { it.isNotBlank() }.forEach { line ->
                    val (id, prompt) = line.split("\t", limit = 2)
                    when (val r = if (enhanced) checker.checkEnhanced(prompt) else checker.check(prompt)) {
                        is SafetyResult.Blocked -> out.println("$id\tblocked\t${r.category}")
                        SafetyResult.Allowed -> out.println("$id\tallowed\t")
                    }
                }
            }
        }
        "instructions" -> File(args[1]).writeText(
            "{\"enhancer\": ${json(ENHANCER_SYSTEM_INSTRUCTION)}, \"safety\": ${json(SAFETY_SYSTEM_INSTRUCTION)}, " +
                "\"negative_prompt\": ${json(SAFETY_NEGATIVE_PROMPT)}, " +
                "\"image_thresholds\": {\"total\": ${ImageSafetyPolicy.MAX_UNSAFE_TOTAL}, " +
                "\"porn\": ${ImageSafetyPolicy.MAX_PORN}, \"hentai\": ${ImageSafetyPolicy.MAX_HENTAI}, " +
                "\"sexy\": ${ImageSafetyPolicy.MAX_SEXY}}}",
        )
        else -> error("usage: filter|filter-enhanced <in> <out> | instructions <out>")
    }
}

private fun json(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
