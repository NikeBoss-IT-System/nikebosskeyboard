package com.nikeboss.keyboard

/** Правила набора без зависимостей от Android, чтобы их можно было тестировать. */
object TextRules {

    private const val PUNCTUATION = ".,!?;:…"

    fun isPunctuation(c: Char) = c in PUNCTUATION

    /** Двойной пробел даёт точку только после слова или числа. */
    fun isDoubleSpacePeriod(before: CharSequence): Boolean =
        before.length >= 2 &&
            before[before.length - 1] == ' ' &&
            before[before.length - 2].isLetterOrDigit()

    fun currentWord(before: CharSequence): String =
        before.toString().takeLastWhile { it.isLetter() || it == '\'' || it == '-' }

    /** Не проверяем короткие слова, аббревиатуры и латиницу. */
    fun shouldSpellCheck(word: String): Boolean =
        word.length >= 3 &&
            word.all { it.lowercaseChar() in 'а'..'я' || it.lowercaseChar() == 'ё' || it == '-' } &&
            word.drop(1).none { it.isUpperCase() }

    /** На сколько символов сдвинуть курсор при свайпе на dx пикселей. */
    fun cursorSteps(dx: Float, step: Float): Int = (dx / step).toInt()

    fun matchCase(typed: String, word: String): String = when {
        word.drop(1).any { it.isUpperCase() } -> word
        typed.length > 1 && typed.all { !it.isLetter() || it.isUpperCase() } -> word.uppercase()
        typed.firstOrNull()?.isUpperCase() == true -> word.replaceFirstChar { it.uppercase() }
        else -> word
    }
}
