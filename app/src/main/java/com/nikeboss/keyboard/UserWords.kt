package com.nikeboss.keyboard

/** Личные слова пользователя. Слово считается выученным после двух раз. */
class UserWords(saved: Collection<String> = emptyList()) {

    private val counts = LinkedHashMap<String, Int>()

    init {
        saved.forEach {
            val count = it.substringAfter(' ', "").toIntOrNull() ?: return@forEach
            counts[it.substringBefore(' ')] = count
        }
    }

    fun add(word: String) {
        val key = word.lowercase()
        counts[key] = (counts[key] ?: 0) + 1
        // при переполнении выбрасываем самое редкое из старых
        if (counts.size > LIMIT) {
            counts.entries.filter { it.key != key }.minByOrNull { it.value }?.let { counts.remove(it.key) }
        }
    }

    fun isKnown(word: String) = (counts[word.lowercase()] ?: 0) >= 2

    fun suggest(prefix: String, max: Int = 3): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        return counts.entries
            .filter { it.value >= 2 && it.key != p && it.key.startsWith(p) }
            .sortedByDescending { it.value }
            .take(max)
            .map { it.key }
    }

    fun serialize(): Set<String> = counts.map { "${it.key} ${it.value}" }.toSet()

    private companion object {
        const val LIMIT = 2000
    }
}
