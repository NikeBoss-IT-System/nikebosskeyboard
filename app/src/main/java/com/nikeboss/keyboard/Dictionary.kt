package com.nikeboss.keyboard

/** Словарь подсказок. Слова на входе идут от самых частых к редким. */
class Dictionary(wordsByFrequency: List<String>) {

    private class Entry(val key: String, val word: String, val rank: Int)

    private val entries = wordsByFrequency
        .mapIndexed { rank, word -> Entry(normalize(word), word, rank) }
        .sortedBy { it.key }

    fun suggest(prefix: String, max: Int = 3): List<String> {
        val p = normalize(prefix)
        if (p.isEmpty()) return emptyList()

        var low = 0
        var high = entries.size
        while (low < high) {
            val mid = (low + high) / 2
            if (entries[mid].key < p) low = mid + 1 else high = mid
        }

        val best = ArrayList<Entry>(max + 1)
        var i = low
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
