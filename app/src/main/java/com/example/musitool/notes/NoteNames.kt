package com.example.musitool.notes

import kotlin.math.abs

enum class NamingMode(val label: String, val description: String) {
    SOSTENIDOS("Solo ♯", "Un solo nombre por nota, con sostenidos (C♯, D♯, F♯…)."),
    BEMOLES("Solo ♭", "Un solo nombre por nota, con bemoles (D♭, E♭, G♭…)."),
    ENARMONICOS("♯ y ♭", "Las notas alteradas aparecen con ambos nombres: C♯ y D♭, D♯ y E♭…"),
    COMPLETOS(
        "Todas",
        "Todos los nombres posibles, como aparecen en los acordes: E♯, F♭, B♯, C♭ y dobles " +
                "alteraciones (C♯♯ = D, D♭♭ = C…). ♯♯ sube 2 semitonos y ♭♭ baja 2."
    );

    val isEnharmonic: Boolean get() = this == ENARMONICOS || this == COMPLETOS
}

enum class Notation(val label: String) {
    AMERICANA("C D E"),
    LATINA("Do Re Mi")
}

/** Una de las 12 notas de la escala cromática. */
data class PitchClass(val index: Int, val sharpName: String, val flatName: String) {
    val isNatural: Boolean get() = sharpName == flatName
}

/** Nota que se muestra en pantalla: nombre y sus otros nombres enarmónicos. */
data class NoteChoice(val pitchClass: Int, val name: String, val enharmonics: List<String>)

object NoteNames {

    private const val LETTERS = "CDEFGAB"
    private val NATURAL_PC = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val UNUSUAL_SINGLE = setOf("E♯", "B♯", "F♭", "C♭")

    val pitchClasses = listOf(
        PitchClass(0, "C", "C"),
        PitchClass(1, "C♯", "D♭"),
        PitchClass(2, "D", "D"),
        PitchClass(3, "D♯", "E♭"),
        PitchClass(4, "E", "E"),
        PitchClass(5, "F", "F"),
        PitchClass(6, "F♯", "G♭"),
        PitchClass(7, "G", "G"),
        PitchClass(8, "G♯", "A♭"),
        PitchClass(9, "A", "A"),
        PitchClass(10, "A♯", "B♭"),
        PitchClass(11, "B", "B")
    )

    val naturalIndices: Set<Int> = pitchClasses.filter { it.isNatural }.map { it.index }.toSet()
    val accidentalIndices: Set<Int> = pitchClasses.filterNot { it.isNatural }.map { it.index }.toSet()

    private val latinNames = mapOf(
        'C' to "Do", 'D' to "Re", 'E' to "Mi", 'F' to "Fa",
        'G' to "Sol", 'A' to "La", 'B' to "Si"
    )

    /** Convierte "C♯" a "Do♯" si la notación es latina. */
    fun format(name: String, notation: Notation): String =
        if (notation == Notation.AMERICANA) name
        else (latinNames[name.first()] ?: name.first().toString()) + name.drop(1)

    fun accidentals(count: Int): String = when {
        count > 0 -> "♯".repeat(count)
        count < 0 -> "♭".repeat(-count)
        else -> ""
    }

    /** Todos los nombres de una nota (hasta doble ♯ o doble ♭), los más simples primero. */
    fun allSpellings(pc: Int): List<String> =
        LETTERS.indices.mapNotNull { i ->
            val diff = ((pc - NATURAL_PC[i]) % 12 + 12) % 12
            val accidental = if (diff > 6) diff - 12 else diff
            if (accidental in -2..2) accidental to (LETTERS[i] + accidentals(accidental)) else null
        }.sortedBy { abs(it.first) }.map { it.second }

    /** true para nombres poco comunes: dobles alteraciones o E♯, B♯, F♭, C♭. */
    fun isUnusual(name: String): Boolean =
        name.contains("♯♯") || name.contains("♭♭") || name in UNUSUAL_SINGLE

    /** Nombre común de una nota, ej. "A" o "C♯/D♭". */
    fun simpleName(pc: Int, notation: Notation): String {
        val p = pitchClasses[pc]
        return if (p.isNatural) format(p.sharpName, notation)
        else "${format(p.sharpName, notation)}/${format(p.flatName, notation)}"
    }

    /** Lista de nombres posibles según las notas activas y el modo de nombres. */
    fun choicesFor(enabled: Set<Int>, mode: NamingMode): List<NoteChoice> =
        pitchClasses.filter { it.index in enabled }.flatMap { pc ->
            when (mode) {
                NamingMode.SOSTENIDOS -> listOf(NoteChoice(pc.index, pc.sharpName, emptyList()))
                NamingMode.BEMOLES -> listOf(NoteChoice(pc.index, pc.flatName, emptyList()))
                NamingMode.ENARMONICOS ->
                    if (pc.isNatural) listOf(NoteChoice(pc.index, pc.sharpName, emptyList()))
                    else listOf(
                        NoteChoice(pc.index, pc.sharpName, listOf(pc.flatName)),
                        NoteChoice(pc.index, pc.flatName, listOf(pc.sharpName))
                    )
                NamingMode.COMPLETOS -> {
                    val all = allSpellings(pc.index)
                    all.map { name -> NoteChoice(pc.index, name, all - name) }
                }
            }
        }

    /** Texto del botón de selección de cada nota. */
    fun chipLabel(pc: PitchClass, mode: NamingMode, notation: Notation): String = when {
        pc.isNatural -> format(pc.sharpName, notation)
        mode == NamingMode.SOSTENIDOS -> format(pc.sharpName, notation)
        mode == NamingMode.BEMOLES -> format(pc.flatName, notation)
        else -> "${format(pc.sharpName, notation)}/${format(pc.flatName, notation)}"
    }
}