package com.nikeboss.keyboard

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max

/** Умные попадания: у границы клавиш побеждает буква, вероятная по словарю. */
object TouchModel {

    class Target(val letter: Char, val left: Float, val top: Float, val right: Float, val bottom: Float)

    /** Возвращает индекс клавиши или -1, если решать должна обычная геометрия. */
    fun pick(x: Float, y: Float, targets: List<Target>, weights: Map<Char, Float>): Int {
        if (weights.isEmpty()) return -1
        val total = weights.values.sum()
        var best = -1
        var bestScore = 0.0
        targets.forEachIndexed { i, t ->
            val dx = (x - (t.left + t.right) / 2) / (t.right - t.left)
            val dy = (y - (t.top + t.bottom) / 2) / (t.bottom - t.top)
            // попадание в середину клавиши не переназначаем никогда
            if (abs(dx) < 0.25f && abs(dy) < 0.3f) return i
            if (max(abs(dx), abs(dy)) > 1.2f) return@forEachIndexed
            val probability = (weights[t.letter] ?: 0f) / total
            val score = exp(-(dx * dx + dy * dy) / (2 * 0.38 * 0.38)) * (probability + 0.03)
            if (score > bestScore) {
                bestScore = score
                best = i
            }
        }
        return best
    }
}
