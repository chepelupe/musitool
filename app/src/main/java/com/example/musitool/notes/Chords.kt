package com.example.musitool.notes

import kotlin.random.Random

enum class TrainerMode(val label: String) {
    NOTAS("Notas"),
    ACORDES("Acordes")
}

enum class ChordCategory(val label: String) {
    TRIADA("Tríadas"),
    CUATRIADA("Cuatríadas")
}

/** Cómo se muestra la inversión en pantalla. */
enum class InversionDisplay(val label: String, val description: String) {
    CIFRADO("Cifrado con barra", "Ej.: C/G. Así aparece en partituras y cancioneros."),
    TEXTO("Nombre + inversión", "Ej.: C · 2ª inversión. Te obliga a recordar las notas del acorde.")
}

/** Intervalo desde la fundamental: semitonos y grado (3 = tercera, 5 = quinta…). */
data class ChordInterval(val semitones: Int, val degree: Int)

private fun iv(semitones: Int, degree: Int) = ChordInterval(semitones, degree)

enum class ChordType(
    val label: String,
    val suffix: String,
    val category: ChordCategory,
    val intervals: List<ChordInterval>
) {
    // Tríadas
    MAYOR("Mayor", "", ChordCategory.TRIADA, listOf(iv(0, 1), iv(4, 3), iv(7, 5))),
    MENOR("Menor", "m", ChordCategory.TRIADA, listOf(iv(0, 1), iv(3, 3), iv(7, 5))),
    DISMINUIDO("Disminuido", "dim", ChordCategory.TRIADA, listOf(iv(0, 1), iv(3, 3), iv(6, 5))),
    AUMENTADO("Aumentado", "aug", ChordCategory.TRIADA, listOf(iv(0, 1), iv(4, 3), iv(8, 5))),
    SUS2("Sus 2", "sus2", ChordCategory.TRIADA, listOf(iv(0, 1), iv(2, 2), iv(7, 5))),
    SUS4("Sus 4", "sus4", ChordCategory.TRIADA, listOf(iv(0, 1), iv(5, 4), iv(7, 5))),

    // Cuatríadas
    MAYOR7("Mayor 7", "maj7", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(4, 3), iv(7, 5), iv(11, 7))),
    DOMINANTE7("Dominante 7", "7", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(4, 3), iv(7, 5), iv(10, 7))),
    MENOR7("Menor 7", "m7", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(3, 3), iv(7, 5), iv(10, 7))),
    MENOR_MAYOR7("Menor-mayor 7", "m(maj7)", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(3, 3), iv(7, 5), iv(11, 7))),
    SEMIDISMINUIDO("Semidisminuido", "m7♭5", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(3, 3), iv(6, 5), iv(10, 7))),
    DISMINUIDO7("Disminuido 7", "dim7", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(3, 3), iv(6, 5), iv(9, 7))),
    AUMENTADO7("Aumentado 7", "7♯5", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(4, 3), iv(8, 5), iv(10, 7))),
    SUS4_7("7 sus4", "7sus4", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(5, 4), iv(7, 5), iv(10, 7))),
    SEXTA("Mayor 6", "6", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(4, 3), iv(7, 5), iv(9, 6))),
    MENOR6("Menor 6", "m6", ChordCategory.CUATRIADA, listOf(iv(0, 1), iv(3, 3), iv(7, 5), iv(9, 6)));

    val size: Int get() = intervals.size

    val isDiminished: Boolean
        get() = this == DISMINUIDO || this == DISMINUIDO7 || this == SEMIDISMINUIDO

    val hasMinorThird: Boolean
        get() = intervals.any { it.degree == 3 && it.semitones == 3 }
}

enum class Inversion(val index: Int, val chipLabel: String, val description: String) {
    FUNDAMENTAL(0, "Fund.", "Estado fundamental"),
    PRIMERA(1, "1ª inv.", "1ª inversión"),
    SEGUNDA(2, "2ª inv.", "2ª inversión"),
    TERCERA(3, "3ª inv.", "3ª inversión")
}

/** Nota del acorde con su nombre bien escrito (ej. E♭ y no D♯ en Cm). */
data class SpelledTone(val name: String, val pc: Int)

object ChordSpelling {
    private const val LETTERS = "CDEFGAB"
    private val NATURAL_PC = intArrayOf(0, 2, 4, 5, 7, 9, 11)

    fun spell(rootName: String, rootPc: Int, interval: ChordInterval): SpelledTone {
        val rootLetter = LETTERS.indexOf(rootName.first())
        val letterIndex = (rootLetter + interval.degree - 1) % 7
        val pc = (rootPc + interval.semitones) % 12
        val diff = ((pc - NATURAL_PC[letterIndex]) % 12 + 12) % 12
        val accidental = if (diff > 6) diff - 12 else diff
        return SpelledTone(LETTERS[letterIndex] + NoteNames.accidentals(accidental), pc)
    }
}

data class ChordChoice(
    val rootPc: Int,
    val rootName: String,
    val altRootName: String?,          // nombre enarmónico de la fundamental (modo enarmónico)
    val type: ChordType,
    val inversion: Inversion,
    val practicalNames: Boolean = false // simplifica el bajo del cifrado (B♭♭ -> A)
) {
    /** Notas en estado fundamental. */
    val tones: List<SpelledTone>
        get() = type.intervals.map { ChordSpelling.spell(rootName, rootPc, it) }

    /** Notas ordenadas según la inversión (la primera es el bajo). */
    val voicedTones: List<SpelledTone>
        get() {
            val t = tones
            return t.drop(inversion.index) + t.take(inversion.index)
        }

    /** Cifrado del acorde, ej. "Am7/G". Con showBass = false solo "Am7". */
    fun symbol(notation: Notation, useAlternative: Boolean = false, showBass: Boolean = true): String {
        val root = if (useAlternative && altRootName != null) altRootName else rootName
        val separator = if (notation == Notation.LATINA && type.suffix.isNotEmpty()) " " else ""
        val base = NoteNames.format(root, notation) + separator + type.suffix
        if (!showBass || inversion == Inversion.FUNDAMENTAL) return base

        val bass = ChordSpelling.spell(root, rootPc, type.intervals[inversion.index])
        val bassName = if (practicalNames && NoteNames.isUnusual(bass.name)) {
            val useFlats = root.contains('♭') || root == "F"
            val pc = NoteNames.pitchClasses[bass.pc]
            if (useFlats) pc.flatName else pc.sharpName
        } else {
            bass.name
        }
        return base + "/" + NoteNames.format(bassName, notation)
    }

    /** Texto principal según la opción elegida: "C/G" o "C" (la inversión se muestra aparte). */
    fun displayName(notation: Notation, display: InversionDisplay, useAlternative: Boolean = false): String =
        symbol(notation, useAlternative, showBass = display == InversionDisplay.CIFRADO)
}

object ChordGenerator {

    // Nombres de fundamental más usados en la práctica para las notas alteradas
    private val MAJOR_ROOTS = mapOf(1 to "D♭", 3 to "E♭", 6 to "F♯", 8 to "A♭", 10 to "B♭")
    private val MINOR_ROOTS = mapOf(1 to "C♯", 3 to "E♭", 6 to "F♯", 8 to "G♯", 10 to "B♭")
    private val DIMINISHED_ROOTS = mapOf(1 to "C♯", 3 to "D♯", 6 to "F♯", 8 to "G♯", 10 to "A♯")

    fun isPossible(roots: Set<Int>, types: Set<ChordType>, inversions: Set<Inversion>): Boolean =
        roots.isNotEmpty() && types.any { type -> inversions.any { it.index < type.size } }

    fun random(
        roots: Set<Int>,
        namingMode: NamingMode,
        types: Set<ChordType>,
        inversions: Set<Inversion>,
        practicalNames: Boolean,
        previous: ChordChoice?
    ): ChordChoice? {
        val validTypes = types.filter { type -> inversions.any { it.index < type.size } }
        if (roots.isEmpty() || validTypes.isEmpty()) return null

        var candidate: ChordChoice
        var attempts = 0
        do {
            val type = validTypes.random()
            val inversion = inversions.filter { it.index < type.size }.random()
            val rootIndex = roots.random()
            val pitchClass = NoteNames.pitchClasses.first { it.index == rootIndex }
            val names = rootNames(pitchClass, type, namingMode, practicalNames)
            candidate = ChordChoice(pitchClass.index, names.first, names.second, type, inversion, practicalNames)
            attempts++
        } while (
            previous != null && attempts < 10 &&
            candidate.rootPc == previous.rootPc &&
            candidate.type == previous.type &&
            candidate.inversion == previous.inversion
        )
        return candidate
    }

    /** Devuelve (nombre de la fundamental, nombre enarmónico o null). */
    private fun rootNames(
        pitchClass: PitchClass,
        type: ChordType,
        namingMode: NamingMode,
        practicalNames: Boolean
    ): Pair<String, String?> {
        if (pitchClass.isNatural) return pitchClass.sharpName to null

        if (practicalNames) {
            val table = when {
                type.isDiminished -> DIMINISHED_ROOTS
                type.hasMinorThird -> MINOR_ROOTS
                else -> MAJOR_ROOTS
            }
            val primary = table.getValue(pitchClass.index)
            val other = if (primary == pitchClass.sharpName) pitchClass.flatName else pitchClass.sharpName
            return primary to (if (namingMode.isEnharmonic) other else null)
        }

        return when {
            namingMode == NamingMode.SOSTENIDOS -> pitchClass.sharpName to null
            namingMode == NamingMode.BEMOLES -> pitchClass.flatName to null
            Random.nextBoolean() -> pitchClass.sharpName to pitchClass.flatName
            else -> pitchClass.flatName to pitchClass.sharpName
        }
    }
}

/** Posición en guitarra: 6 valores, índice 0 = 6ª cuerda (E grave). -1 = no se toca, 0 = al aire. */
data class GuitarVoicing(val frets: List<Int>)

object ChordVoicings {

    private val GUITAR_OPEN = intArrayOf(40, 45, 50, 55, 59, 64) // E2 A2 D3 G3 B3 E4 (MIDI)
    const val PIANO_START = 48 // C3

    /** Notas MIDI para piano en posición cerrada, empezando por el bajo de la inversión. */
    fun piano(chord: ChordChoice): List<Int> {
        val voiced = chord.voicedTones
        val result = mutableListOf(PIANO_START + voiced.first().pc)
        for (tone in voiced.drop(1)) {
            val current = result.last()
            var step = (tone.pc - current % 12 + 12) % 12
            if (step == 0) step = 12
            result.add(current + step)
        }
        return result
    }

    /** Busca la posición más cómoda en guitarra que respete el bajo de la inversión. */
    fun guitar(chord: ChordChoice): GuitarVoicing? {
        val tones = chord.tones
        val chordPcs = tones.map { it.pc }.toSet()
        val bassPc = chord.voicedTones.first().pc
        // En cuatríadas se permite omitir la quinta justa (es lo más común en guitarra)
        val required = tones.filterIndexed { i, _ ->
            !(tones.size == 4 && chord.type.intervals[i].semitones == 7)
        }.map { it.pc }.toSet()

        var best: IntArray? = null
        var bestScore = Int.MIN_VALUE
        val current = IntArray(6)

        for (start in 1..12) {
            val options = Array(6) { s ->
                buildList {
                    add(-1)
                    if (GUITAR_OPEN[s] % 12 in chordPcs) add(0)
                    for (f in start..start + 3) {
                        if ((GUITAR_OPEN[s] + f) % 12 in chordPcs) add(f)
                    }
                }
            }

            fun explore(stringIndex: Int) {
                if (stringIndex == 6) {
                    val score = score(current, required, bassPc)
                    if (score != null && score > bestScore) {
                        bestScore = score
                        best = current.copyOf()
                    }
                    return
                }
                for (fret in options[stringIndex]) {
                    current[stringIndex] = fret
                    explore(stringIndex + 1)
                }
            }
            explore(0)
        }
        return best?.let { GuitarVoicing(it.toList()) }
    }

    /** Nombre de la nota que suena en cada cuerda ("" si no se toca). */
    fun guitarNoteNames(chord: ChordChoice, voicing: GuitarVoicing, notation: Notation): List<String> {
        val namesByPc = chord.tones.associate { it.pc to it.name }
        return voicing.frets.mapIndexed { s, fret ->
            if (fret < 0) "" else {
                val pc = (GUITAR_OPEN[s] + fret) % 12
                namesByPc[pc]?.let { NoteNames.format(it, notation) } ?: ""
            }
        }
    }

    private fun score(frets: IntArray, required: Set<Int>, bassPc: Int): Int? {
        val played = (0 until 6).filter { frets[it] >= 0 }
        if (played.size < maxOf(3, required.size)) return null
        if (played.last() - played.first() + 1 != played.size) return null

        val pitches = played.map { GUITAR_OPEN[it] + frets[it] }
        if (pitches.min() != pitches.first() || pitches.first() % 12 != bassPc) return null
        if (!pitches.map { it % 12 }.toSet().containsAll(required)) return null

        val fretted = played.filter { frets[it] > 0 }
        val opens = played.filter { frets[it] == 0 }
        var minFret = 0
        var span = 0
        var fingers = 0
        if (fretted.isNotEmpty()) {
            val values = fretted.map { frets[it] }
            minFret = values.min()
            val maxFret = values.max()
            span = maxFret - minFret
            if (span > 3) return null
            if (opens.isNotEmpty() && maxFret > 3) return null

            val atMin = fretted.filter { frets[it] == minFret }
            val others = fretted.count { frets[it] > minFret }
            val barreOk = atMin.size > 1 && opens.none { it > atMin.first() && it < atMin.last() }
            fingers = others + if (barreOk) 1 else atMin.size
            if (fingers > 4) return null
        }
        return played.size * 14 - minFret * 5 - span * span * 3 + opens.size * 3 - fingers * 2
    }
}