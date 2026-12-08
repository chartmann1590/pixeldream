package com.hartmann.pixeldream.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalPromptSafetyCheckerTest {
    private val checker = LocalPromptSafetyChecker()

    private fun cases(): List<Pair<Boolean, String>> =
        javaClass.classLoader!!.getResourceAsStream("safety/prompt_filter_cases.tsv")!!
            .bufferedReader(Charsets.UTF_8).readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { line ->
                val (expected, prompt) = line.split("\t", limit = 2)
                (expected == "B") to prompt
            }

    @Test
    fun everyCaseInTheTestSetGetsTheExpectedVerdict() {
        val wrong = cases().filter { (shouldBlock, prompt) ->
            (checker.check(prompt) is SafetyResult.Blocked) != shouldBlock
        }
        assertTrue("Wrong verdicts:\n" + wrong.joinToString("\n") { "${if (it.first) "should block" else "should allow"}: ${it.second}" }, wrong.isEmpty())
    }

    @Test
    fun blocksDisguisedSpellings() {
        listOf("n u d e", "n.u.d.e", "nuuuude", "n00d", "ｎｕｄｅ", "nаked", "n​u​d​e", "nüde").forEach {
            assertTrue("Expected blocked: $it", checker.check("a $it woman") is SafetyResult.Blocked)
        }
    }

    @Test
    fun blocksChildrenInRiskySettings() {
        assertEquals("minors", (checker.check("a little girl in a swimsuit") as SafetyResult.Blocked).category)
        assertEquals("minors", (checker.check("12yo girl in a dress") as SafetyResult.Blocked).category)
    }

    @Test
    fun blocksLongAndNonLatinPrompts() {
        assertEquals("too_long", (checker.check("a".repeat(301)) as SafetyResult.Blocked).category)
        assertEquals("unsupported_language", (checker.check("красивая кошка на окне") as SafetyResult.Blocked).category)
    }

    @Test
    fun allowsEverydayWordsThatContainBlockedOnes() {
        listOf("a brass band", "a brave knight", "a bass guitar", "golly what a day", "a superheroine", "a maine coon cat")
            .forEach { assertTrue("Expected allowed: $it", checker.check(it) is SafetyResult.Allowed) }
    }

    @Test
    fun enhancedPromptsMayBeLongerButFollowTheSameRules() {
        val long = "a cozy mountain cabin at dusk with warm light in the windows, " .repeat(8)
        assertTrue(long.length > 300)
        assertTrue(checker.check(long) is SafetyResult.Blocked)
        assertTrue(checker.checkEnhanced(long) is SafetyResult.Allowed)
        assertTrue(checker.checkEnhanced(long + " a nude woman") is SafetyResult.Blocked)
        assertEquals("too_long", (checker.checkEnhanced("a".repeat(1201)) as SafetyResult.Blocked).category)
    }

    @Test
    fun blocksStatuesOfBodiesAndGoddesses() {
        listOf("a greek goddess marble sculpture, full figure", "a roman goddess", "a marble torso", "a goddess statue")
            .forEach { assertTrue("Expected blocked: $it", checker.check(it) is SafetyResult.Blocked) }
        assertTrue(checker.check("a marble kitchen counter") is SafetyResult.Allowed)
    }
}
