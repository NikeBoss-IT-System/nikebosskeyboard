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

    @Test fun bigSpellList() {
        val checker = SpellChecker(File("src/main/assets/spell_ru.bin").readBytes())
        listOf("привет", "клавиатура", "а", "ёлка").forEach { assertTrue(it, checker.isKnown(it)) }
        assertFalse(checker.isKnown("прювет"))
    }

    @Test fun typoCorrection() {
        assertTrue(load("ru").corrections("прмвет").contains("привет"))
    }

    @Test fun touchNearBorderFollowsDictionary() {
        val keys = listOf(TouchModel.Target('а', 0f, 0f, 100f, 100f), TouchModel.Target('п', 100f, 0f, 200f, 100f))
        assertEquals(1, TouchModel.pick(95f, 50f, keys, mapOf('п' to 1f)))
        assertEquals(0, TouchModel.pick(50f, 50f, keys, mapOf('п' to 1f)))
        assertEquals(-1, TouchModel.pick(95f, 50f, keys, emptyMap()))
    }

    @Test fun learnsUserWordAfterTwoTimes() {
        val words = UserWords()
        words.add("Щас")
        assertFalse(words.isKnown("щас"))
        words.add("щас")
        assertEquals(listOf("щас"), UserWords(words.serialize()).suggest("ща"))
    }

    @Test fun keepsBrandSpelling() {
        val words = UserWords()
        repeat(2) { words.add("NikeBoss") }
        val found = UserWords(words.serialize()).suggest("Nike").single()
        assertEquals("NikeBoss", TextRules.matchCase("Nike", found))
    }

    @Test fun cursorSwipe() {
        assertEquals(0, TextRules.cursorSteps(9f, 10f))
        assertEquals(2, TextRules.cursorSteps(25f, 10f))
        assertEquals(-2, TextRules.cursorSteps(-25f, 10f))
    }

    @Test fun wordAndCase() {
        assertEquals("при", TextRules.currentWord("Ну (при"))
        assertEquals("", TextRules.currentWord("2026"))
        assertEquals("Привет", TextRules.matchCase("При", "привет"))
        assertEquals("ПРИВЕТ", TextRules.matchCase("ПРИ", "привет"))
    }
}
