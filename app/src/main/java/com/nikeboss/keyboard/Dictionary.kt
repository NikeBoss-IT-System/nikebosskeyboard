package com.nikeboss.keyboard

/** Словарь подсказок. Слова на входе идут от самых частых к редким. */
class Dictionary(wordsByFrequency: List<String>) {

    private class Entry(val key: String, val word: String, val rank: Int)

    private val entries = wordsByFrequency
        .mapIndexed { rank, word -> Entry(normalize(word), word, rank) }
        .sortedBy { it.key }

    private val ranks = HashMap<String, Int>().also { map ->
        entries.forEach { map[it.key] = minOf(it.rank, map[it.key] ?: it.rank) }
    }

    fun contains(word: String) = normalize(word) in ranks

    private fun lowerBound(p: String): Int {
        var low = 0
        var high = entries.size
        while (low < high) {
            val mid = (low + high) / 2
            if (entries[mid].key < p) low = mid + 1 else high = mid
        }
        return low
    }

    private val firstLetters by lazy { weightsFor("") }

    /** Насколько вероятна каждая следующая буква после prefix. */
    fun nextLetters(prefix: String): Map<Char, Float> =
        if (prefix.isEmpty()) firstLetters else weightsFor(normalize(prefix))

    private fun weightsFor(p: String): Map<Char, Float> {
        val result = HashMap<Char, Float>()
        var i = lowerBound(p)
        while (i < entries.size && entries[i].key.startsWith(p)) {
            val e = entries[i++]
            if (e.key.length > p.length) {
                val c = e.key[p.length]
                result[c] = (result[c] ?: 0f) + 1f / (e.rank + 10)
            }
        }
        return result
    }

    /** Замены в одну правку: пропуск, лишняя, соседние местами, не та буква. */
    fun corrections(word: String, max: Int = 3): List<String> {
        val w = normalize(word)
        if (w.length < 3 || w in ranks) return emptyList()
        val alphabet = if (w.any { it in 'а'..'я' }) "абвгдежзийклмнопрстуфхцчшщъыьэюя" else "abcdefghijklmnopqrstuvwxyz"
        val found = HashMap<String, Int>()
        fun check(candidate: String) {
            val rank = ranks[candidate] ?: return
            found[candidate] = rank
        }
        for (i in 0..w.length) {
            val head = w.substring(0, i)
            val tail = w.substring(i)
            if (tail.isNotEmpty()) check(head + tail.drop(1))
            if (tail.length > 1) check(head + tail[1] + tail[0] + tail.drop(2))
            for (c in alphabet) {
                check(head + c + tail)
                if (tail.isNotEmpty()) check(head + c + tail.drop(1))
            }
        }
        return found.entries.sortedBy { it.value }.take(max).map { entries[lowerBound(it.key)].word }
    }

    fun suggest(prefix: String, max: Int = 3): List<String> {
        val p = normalize(prefix)
        if (p.isEmpty()) return emptyList()

        val best = ArrayList<Entry>(max + 1)
        var i = lowerBound(p)
        while (i < entries.size && entries[i].key.startsWith(p)) {
            val e = entries[i++]
            if (e.word == prefix.lowercase()) continue
            var pos = best.size
            while (pos > 0 && best[pos - 1].rank > e.rank) pos--
            if (pos < max) {
                best.add(pos, e)
                if (best.size > max) best.removeAt(max)
            }
        }
        return best.map { it.word }
    }

    private fun normalize(s: String) = s.lowercase().replace('ё', 'е')
}
