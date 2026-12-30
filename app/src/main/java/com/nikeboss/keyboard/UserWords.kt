package com.nikeboss.keyboard

/** Личные слова пользователя. Слово считается выученным после двух раз. */
class UserWords(saved: Collection<String> = emptyList()) {

    private class Item(var form: String, var count: Int)

    private val items = LinkedHashMap<String, Item>()

    init {
        saved.forEach {
            val count = it.substringAfter(' ', "").toIntOrNull() ?: return@forEach
            val form = it.substringBefore(' ')
            items[form.lowercase()] = Item(form, count)
        }
    }

    fun add(word: String) {
        val key = word.lowercase()
        val item = items.getOrPut(key) { Item(key, 0) }
        item.count++
        // написание вроде NikeBoss сохраняем, а заглавную в начале предложения нет
        if (word.drop(1).any { it.isUpperCase() }) item.form = word
        if (items.size > LIMIT) {
            items.entries.filter { it.key != key }.minByOrNull { it.value.count }?.let { items.remove(it.key) }
        }
    }

    fun isKnown(word: String) = (items[word.lowercase()]?.count ?: 0) >= 2

    fun suggest(prefix: String, max: Int = 3): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        return items.entries
            .filter { it.value.count >= 2 && it.key != p && it.key.startsWith(p) }
            .sortedByDescending { it.value.count }
            .take(max)
            .map { it.value.form }
    }

    fun serialize(): Set<String> = items.values.map { "${it.form} ${it.count}" }.toSet()

    private companion object {
        const val LIMIT = 2000
    }
}
