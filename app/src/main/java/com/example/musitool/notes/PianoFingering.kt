package com.example.musitool.notes

enum class Hand(val label: String) {
    DERECHA("Mano derecha"),
    IZQUIERDA("Mano izquierda")
}

/**
 * Digitación de un acorde en piano (posición cerrada).
 * Los dedos van en el mismo orden que las notas, de la más grave a la más aguda.
 * 1 = pulgar, 2 = índice, 3 = medio, 4 = anular, 5 = meñique.
 */
data class Fingering(val fingers: List<Int>, val alternative: List<Int>?)

/**
 * Digitaciones estándar de los métodos de piano:
 *
 * Tríadas — regla del intervalo junto al meñique:
 *  - Mano derecha: si junto al meñique hay una 3ª se usa 1-3-5; si hay una 4ª, 1-2-5.
 *  - Mano izquierda: si junto al meñique hay una 3ª se usa 5-3-1; si hay una 4ª, 5-2-1.
 *  (Fundamental: D 1-3-5 / I 5-3-1 · 1ª inv.: D 1-2-5 / I 5-3-1 · 2ª inv.: D 1-3-5 / I 5-2-1)
 *
 * Cuatríadas:
 *  - Fundamental: D 1-2-3-5 / I 5-3-2-1 (alternativa D 1-2-4-5 / I 5-4-2-1).
 *  - Inversiones: el intervalo de 2ª se toca con dedos vecinos
 *    (1ª inv.: D 1-2-4-5 / I 5-4-2-1 · 2ª inv.: D 1-2-3-5 / I 5-3-2-1 · 3ª inv.: D 1-2-4-5 / I 5-3-2-1).
 *
 * Para acordes con 2ª (sus2, sus4, sexta) se aplica el mismo principio: la 2ª va entre dedos vecinos.
 */
object PianoFingering {

    /** @param notes notas MIDI de grave a agudo (posición cerrada) */
    fun forNotes(notes: List<Int>, hand: Hand): Fingering {
        val intervals = notes.zipWithNext { low, high -> high - low }
        return when (notes.size) {
            3 -> triad(intervals[0], intervals[1], hand)
            4 -> tetrad(intervals[0], intervals[1], intervals[2], hand)
            else -> Fingering(defaultFingers(notes.size, hand), null)
        }
    }

    /** a = intervalo de abajo, b = intervalo de arriba (en semitonos). */
    private fun triad(a: Int, b: Int, hand: Hand): Fingering = when (hand) {
        Hand.DERECHA -> {
            val middle = when {
                b <= SECOND -> 4          // 2ª arriba (ej. sus4): dedos 4-5 juntos
                a <= SECOND -> 2          // 2ª abajo (ej. sus2): dedos 1-2 juntos
                b >= FOURTH -> 2          // 4ª junto al meñique: 1-2-5
                else -> 3                 // 3ª junto al meñique: 1-3-5
            }
            // Con la 4ª abajo (2ª inversión) también se acepta 1-2-4
            val alternative = if (middle == 3 && a >= FOURTH) listOf(1, 2, 4) else null
            Fingering(listOf(1, middle, 5), alternative)
        }
        Hand.IZQUIERDA -> {
            val middle = when {
                a <= SECOND -> 4          // 2ª abajo: dedos 5-4 juntos
                b <= SECOND -> 2          // 2ª arriba: dedos 2-1 juntos
                a >= FOURTH -> 2          // 4ª junto al meñique: 5-2-1
                else -> 3                 // 3ª junto al meñique: 5-3-1
            }
            Fingering(listOf(5, middle, 1), null)
        }
    }

    /** a, b, c = intervalos de abajo hacia arriba (en semitonos). */
    private fun tetrad(a: Int, b: Int, c: Int, hand: Hand): Fingering = when (hand) {
        Hand.DERECHA -> {
            val main = if (c <= SECOND || a <= SECOND) listOf(1, 2, 4, 5) else listOf(1, 2, 3, 5)
            val alternative = if (main[2] == 3 && b > SECOND) listOf(1, 2, 4, 5) else null
            Fingering(main, alternative)
        }
        Hand.IZQUIERDA -> {
            val main = if (c <= SECOND) listOf(5, 4, 2, 1) else listOf(5, 3, 2, 1)
            val alternative = if (main[1] == 3 && b > SECOND) listOf(5, 4, 2, 1) else null
            Fingering(main, alternative)
        }
    }

    private fun defaultFingers(count: Int, hand: Hand): List<Int> {
        val right = when (count) {
            1 -> listOf(1)
            2 -> listOf(1, 5)
            else -> listOf(1, 2, 3, 4, 5).take(count)
        }
        return if (hand == Hand.DERECHA) right else right.map { 6 - it }.reversed()
    }

    private const val SECOND = 2   // hasta 2 semitonos = intervalo de 2ª
    private const val FOURTH = 5   // 5 semitonos o más = 4ª o mayor
}