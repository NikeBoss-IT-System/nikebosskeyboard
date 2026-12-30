package com.nikeboss.keyboard

/** Большой список словоформ (cp1251, отсортирован): двоичный поиск прямо по байтам. */
class SpellChecker(private val data: ByteArray) {

    private val charset = java.nio.charset.Charset.forName("windows-1251")

    fun isKnown(word: String): Boolean {
        val key = word.lowercase().replace('ё', 'е').toByteArray(charset)
        var low = 0
        var high = data.size
        while (low < high) {
            var start = (low + high) / 2
            while (start > low && data[start - 1] != NEWLINE) start--
            var end = start
            while (end < data.size && data[end] != NEWLINE) end++
            val cmp = compare(start, end, key)
            if (cmp == 0) return true
            if (cmp < 0) low = end + 1 else high = start
        }
        return false
    }

    private fun compare(start: Int, end: Int, key: ByteArray): Int {
        val length = minOf(end - start, key.size)
        for (i in 0 until length) {
            val diff = (data[start + i].toInt() and 0xFF) - (key[i].toInt() and 0xFF)
            if (diff != 0) return diff
        }
        return (end - start) - key.size
    }

    private companion object {
        const val NEWLINE = '\n'.code.toByte()
    }
}
