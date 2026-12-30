package com.nikeboss.keyboard

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {

    private fun load(lang: String) =
        Dictionary(File("src/main/assets/dict_$lang.txt").readLines().filter { it.isNotBlank() })

    @Test fun russianDictionaryGivesSuggestions() {
        val words = load("ru").suggest("при")
        assertEquals(3, words.size)
        assertTrue(words.all { it.startsWith("при") })
    }

    @Test fun englishDictionaryGivesSuggestions() {
        assertTrue(load("en").suggest("Hel").contains("hello"))
    }

    @Test fun suggestionsAreOrderedByFrequency() {
        val d = Dictionary(listOf("дом", "домой", "доктор", "дождь"))
        assertEquals(listOf("дом", "домой", "доктор"), d.suggest("до"))
    }

    @Test fun yoMatchesYe() {
        assertEquals(listOf("ёлка"), Dictionary(listOf("ёлка")).suggest("ел"))
    }

    @Test fun doubleSpace() {
        assertTrue(TextRules.isDoubleSpacePeriod("да "))
        assertFalse(TextRules.isDoubleSpacePeriod(". "))
        assertFalse(TextRules.isDoubleSpacePeriod(", "))
        assertFalse(TextRules.isDoubleSpacePeriod(" "))
    }

    @Test fun wordAndCase() {
        assertEquals("при", TextRules.currentWord("Ну (при"))
        assertEquals("", TextRules.currentWord("2026"))
        assertEquals("Привет", TextRules.matchCase("При", "привет"))
        assertEquals("ПРИВЕТ", TextRules.matchCase("ПРИ", "привет"))
    }
}
