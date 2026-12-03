package com.instareader.next.tts

import com.instareader.next.data.model.SkipRule
import org.junit.Assert.assertEquals
import org.junit.Test

class TextSkipperTest {

    @Test
    fun applySkipRules_removesLiteralAndHandlesInvalidRegexSafely() {
        val text = "Header 2026\nHello World\nHeader 2026"
        val rules = listOf(
            SkipRule(id = 1, audioId = 1, pattern = "header 2026", isRegex = false),
            SkipRule(id = 2, audioId = 1, pattern = "[unclosed", isRegex = true)
        )
        val cleaned = TextSkipper.applySkipRules(text, rules)
        assertEquals("Hello World", cleaned)
    }

    @Test
    fun applySkipRules_regexMatchesPageFooters() {
        val text = "Page 12\nActual content line.\nPage 13"
        val rules = listOf(SkipRule(id = 1, audioId = 1, pattern = "Page \\d+", isRegex = true))
        val cleaned = TextSkipper.applySkipRules(text, rules)
        assertEquals("Actual content line.", cleaned)
    }
}
