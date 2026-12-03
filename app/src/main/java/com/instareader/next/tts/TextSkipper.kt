package com.instareader.next.tts

import com.instareader.next.data.model.SkipRule

/**
 * Applies user-configured skip rules (such as repeated headers, page numbers, or punctuation)
 * to page text before speech synthesis.
 */
object TextSkipper {

    private val MULTI_SPACE_REGEX = Regex("[ \\t]{2,}")
    private val MULTI_NEWLINE_REGEX = Regex("\n{3,}")

    fun applySkipRules(text: String, rules: List<SkipRule>): String {
        if (text.isBlank() || rules.isEmpty()) return text
        var result = text
        for (rule in rules) {
            val pat = rule.pattern
            if (pat.isEmpty()) continue
            result = if (rule.isRegex) {
                runCatching {
                    result.replace(Regex(pat, RegexOption.IGNORE_CASE), " ")
                }.getOrDefault(result)
            } else {
                result.replace(pat, " ", ignoreCase = true)
            }
        }
        return result.replace(MULTI_SPACE_REGEX, " ")
            .replace(MULTI_NEWLINE_REGEX, "\n\n")
            .trim()
    }
}
