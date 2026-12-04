package com.instareader.next.tts

import com.instareader.next.data.model.ReadingNavMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextSplitterTest {

    @Test
    fun buildUnits_pageMode_returnsSingleUnit() {
        val text = "Paragraph one.\n\nParagraph two."
        val units = TextSplitter.buildUnits(text, ReadingNavMode.PAGE, isArabicSpelling = false)
        assertEquals(1, units.size)
        assertEquals(0, units[0].startWordIndex)
        assertEquals(3, units[0].endWordIndex)
    }

    @Test
    fun buildUnits_paragraphMode_tracksWordBounds() {
        val text = "First paragraph here.\nSecond paragraph."
        val units = TextSplitter.buildUnits(text, ReadingNavMode.PARAGRAPH, isArabicSpelling = false)
        assertEquals(2, units.size)
        assertEquals(0, units[0].startWordIndex)
        assertEquals(2, units[0].endWordIndex)
        assertEquals(3, units[1].startWordIndex)
        assertEquals(4, units[1].endWordIndex)
    }

    @Test
    fun buildUnits_wordWithSpelling_spellsArabicLetters() {
        val units = TextSplitter.buildUnits("كتاب", ReadingNavMode.WORD_WITH_SPELLING, isArabicSpelling = true)
        assertEquals(1, units.size)
        assertTrue(units[0].spokenText.contains("كاف"))
        assertTrue(units[0].spokenText.contains("تاء"))
        assertTrue(units[0].spokenText.contains("ألف"))
        assertTrue(units[0].spokenText.contains("باء"))
    }

    @Test
    fun stepSentenceOffset_movesForwardAndBackwardAcrossSentences() {
        val text = "First sentence here. Second sentence follows. Third ends."
        val forward = TextSplitter.stepSentenceOffset(text, currentWordOffsetInUnit = 0, delta = 1)
        assertEquals(3, forward?.first)
        assertTrue(forward?.second?.startsWith("Second sentence") == true)

        val backward = TextSplitter.stepSentenceOffset(text, currentWordOffsetInUnit = 4, delta = -1)
        assertEquals(0, backward?.first)
        assertEquals(text, backward?.second)

        assertNull(TextSplitter.stepSentenceOffset(text, currentWordOffsetInUnit = 0, delta = -1))
    }

    @Test
    fun buildUnits_pageModeLongText_splitsUnderMaxTtsLimitWithoutBreakingWords() {
        val sentence = "Accessible reading works cleanly on real Android devices. "
        val longText = sentence.repeat(140).trim() // ~8000 chars
        assertTrue(longText.length > TextSplitter.MAX_TTS_SPEECH_CHARS)

        val units = TextSplitter.buildUnits(longText, ReadingNavMode.PAGE, isArabicSpelling = false)
        assertTrue(units.size >= 3)
        assertTrue(units.all { it.spokenText.length <= TextSplitter.MAX_TTS_SPEECH_CHARS })
        assertEquals(0, units.first().startWordIndex)
        assertEquals(
            TextSplitter.splitWords(longText).size - 1,
            units.last().endWordIndex
        )
    }

    @Test
    fun sliceFromWordOffset_resumesCleanlyAfterPausedSeek() {
        val text = "One two three four five."
        assertEquals("three four five.", TextSplitter.sliceFromWordOffset(text, 2))
        assertEquals(text, TextSplitter.sliceFromWordOffset(text, 0))
    }
}
