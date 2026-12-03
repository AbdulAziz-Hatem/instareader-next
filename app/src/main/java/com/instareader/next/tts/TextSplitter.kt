package com.instareader.next.tts

import com.instareader.next.data.model.ReadingNavMode
import java.text.BreakIterator
import java.util.Locale

data class SpeechUnit(
    val index: Int,
    val text: String,
    val spokenText: String,
    val startWordIndex: Int,
    val endWordIndex: Int
)

/**
 * Splits page text into navigable speech units matching InstaReader's 4 modes:
 * Page, Paragraph, Word, and Word with Spelling.
 */
object TextSplitter {

    private val WHITESPACE_REGEX = Regex("\\s+")
    private val NEWLINES_REGEX = Regex("\n+")

    fun splitWords(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text.trim().split(WHITESPACE_REGEX).filter { it.isNotEmpty() }
    }

    fun splitParagraphs(text: String): List<String> {
        if (text.isBlank()) return emptyList()
        return text.replace("\r\n", "\n")
            .split(NEWLINES_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun splitSentences(text: String, locale: Locale = Locale.getDefault()): List<String> {
        if (text.isBlank()) return emptyList()
        val iterator = BreakIterator.getSentenceInstance(locale)
        iterator.setText(text)
        val out = mutableListOf<String>()
        var start = iterator.first()
        var end = iterator.next()
        while (end != BreakIterator.DONE) {
            val s = text.substring(start, end).trim()
            if (s.isNotEmpty()) out.add(s)
            start = end
            end = iterator.next()
        }
        return if (out.isEmpty()) listOf(text.trim()) else out
    }

    /**
     * Given [unitText] and the current 0-based word offset inside that unit, moves [delta]
     * sentences forward or backward and returns `(newWordOffsetInUnit, remainingTextToSpeak)`, or
     * `null` when moving past the start/end boundary of the unit.
     */
    fun stepSentenceOffset(
        unitText: String,
        currentWordOffsetInUnit: Int,
        delta: Int,
        locale: Locale = Locale.getDefault()
    ): Pair<Int, String>? {
        val sentences = splitSentences(unitText, locale)
        if (sentences.size <= 1) return null

        val sentenceStartWords = IntArray(sentences.size)
        var cursor = 0
        for (i in sentences.indices) {
            sentenceStartWords[i] = cursor
            cursor += splitWords(sentences[i]).size
        }

        var currentSentenceIdx = 0
        for (i in sentences.indices) {
            if (sentenceStartWords[i] <= currentWordOffsetInUnit) {
                currentSentenceIdx = i
            } else {
                break
            }
        }

        val targetIdx = currentSentenceIdx + delta
        if (targetIdx !in sentences.indices) return null

        val remaining = sentences.drop(targetIdx).joinToString(" ")
        return sentenceStartWords[targetIdx] to remaining
    }

    fun buildUnits(
        cleanText: String,
        mode: ReadingNavMode,
        isArabicSpelling: Boolean
    ): List<SpeechUnit> {
        if (cleanText.isBlank()) return emptyList()
        val allWords = splitWords(cleanText)
        if (allWords.isEmpty()) return emptyList()

        return when (mode) {
            ReadingNavMode.PAGE -> listOf(
                SpeechUnit(
                    index = 0,
                    text = cleanText.trim(),
                    spokenText = cleanText.trim(),
                    startWordIndex = 0,
                    endWordIndex = (allWords.size - 1).coerceAtLeast(0)
                )
            )
            ReadingNavMode.PARAGRAPH -> {
                val paragraphs = splitParagraphs(cleanText)
                var wordCursor = 0
                paragraphs.mapIndexed { idx, para ->
                    val count = splitWords(para).size.coerceAtLeast(1)
                    val startW = wordCursor
                    val endW = (wordCursor + count - 1).coerceAtMost(allWords.lastIndex)
                    wordCursor = (endW + 1).coerceAtMost(allWords.size)
                    SpeechUnit(
                        index = idx,
                        text = para,
                        spokenText = para,
                        startWordIndex = startW,
                        endWordIndex = endW
                    )
                }
            }
            ReadingNavMode.WORD -> allWords.mapIndexed { idx, w ->
                SpeechUnit(
                    index = idx,
                    text = w,
                    spokenText = w,
                    startWordIndex = idx,
                    endWordIndex = idx
                )
            }
            ReadingNavMode.WORD_WITH_SPELLING -> allWords.mapIndexed { idx, w ->
                SpeechUnit(
                    index = idx,
                    text = w,
                    spokenText = formatWordWithSpelling(w, isArabicSpelling),
                    startWordIndex = idx,
                    endWordIndex = idx
                )
            }
        }
    }

    /**
     * Formats a word followed by its character-by-character spelling so blind listeners can verify
     * exact Arabic or Latin spelling.
     */
    fun formatWordWithSpelling(word: String, preferArabicNames: Boolean): String {
        val letters = word.filter { it.isLetterOrDigit() }
        if (letters.isEmpty()) return word
        val spelled = letters.map { ch ->
            when {
                preferArabicNames -> arabicCharName(ch) ?: ch.toString()
                ch in '\u0600'..'\u06FF' -> arabicCharName(ch) ?: ch.toString()
                else -> ch.toString()
            }
        }.joinToString("، ")
        return "$word. $spelled"
    }

    private fun arabicCharName(ch: Char): String? = when (ch) {
        'ا', 'أ', 'إ', 'آ' -> when (ch) {
            'أ' -> "ألف همزة فوق"
            'إ' -> "ألف همزة تحت"
            'آ' -> "ألف مد"
            else -> "ألف"
        }
        'ب' -> "باء"
        'ت' -> "تاء"
        'ث' -> "ثاء"
        'ج' -> "جيم"
        'ح' -> "حاء"
        'خ' -> "خاء"
        'د' -> "دال"
        'ذ' -> "ذال"
        'ر' -> "راء"
        'ز' -> "زاي"
        'س' -> "سين"
        'ش' -> "شين"
        'ص' -> "صاد"
        'ض' -> "ضاد"
        'ط' -> "طاء"
        'ظ' -> "ظاء"
        'ع' -> "عين"
        'غ' -> "غين"
        'ف' -> "فاء"
        'ق' -> "قاف"
        'ك' -> "كاف"
        'ل' -> "لام"
        'م' -> "ميم"
        'ن' -> "نون"
        'ه' -> "هاء"
        'ة' -> "تاء مربوطة"
        'و' -> "واو"
        'ؤ' -> "واو همزة"
        'ي' -> "ياء"
        'ى' -> "ألف مقصورة"
        'ئ' -> "ياء همزة"
        'ء' -> "همزة"
        else -> null
    }
}
