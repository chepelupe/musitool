package com.example.musitool.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Lo que el micrófono escuchó.
 * @param levels  nota MIDI -> intensidad relativa (0..1)
 * @param chroma  intensidad relativa de cada clase de nota (0 = C … 11 = B), de 0 a 1
 * @param bassPc  clase de la nota más grave con intensidad suficiente
 */
data class HeardChord(val levels: Map<Int, Float>, val chroma: List<Float>, val bassPc: Int) {
    val notes: List<Int> get() = levels.keys.sorted()
}

private data class Peak(val freq: Float, val mag: Float)

/**
 * Reconoce las notas de un acorde a partir de un bloque de audio:
 * 1) FFT con ventana de Hann
 * 2) Picos del espectro (con interpolación parabólica)
 * 3) A cada pico se le resta la energía que aportarían los armónicos de notas más graves.
 *    Si queda suficiente energía, se considera una nota tocada (así una E4 real no se pierde
 *    aunque coincida con un armónico de C2 o A2).
 * 4) Agrupa por nota MIDI y por clase de nota
 */
class ChordRecognizer(private val sampleRate: Int, private val size: Int) {

    private val window = FloatArray(size) { (0.5 - 0.5 * cos(2.0 * PI * it / (size - 1))).toFloat() }
    private val re = FloatArray(size)
    private val im = FloatArray(size)
    private val magnitudes = FloatArray(size / 2)

    fun analyze(samples: FloatArray): HeardChord? {
        for (i in 0 until size) {
            re[i] = samples[i] * window[i]
            im[i] = 0f
        }
        Fft.transform(re, im)

        var max = 0f
        for (k in 0 until size / 2) {
            val m = sqrt(re[k] * re[k] + im[k] * im[k])
            magnitudes[k] = m
            if (m > max) max = m
        }
        if (max <= 0f) return null

        // 1) Picos del espectro
        val df = sampleRate.toFloat() / size
        val threshold = max * PEAK_THRESHOLD
        val peaks = mutableListOf<Peak>()
        for (k in 2 until size / 2 - 1) {
            val b = magnitudes[k]
            if (b > threshold && b >= magnitudes[k - 1] && b > magnitudes[k + 1]) {
                val a = magnitudes[k - 1]
                val c = magnitudes[k + 1]
                val denominator = a - 2 * b + c
                val delta = if (denominator != 0f) 0.5f * (a - c) / denominator else 0f
                val freq = (k + delta) * df
                if (freq in MIN_FREQ..MAX_FREQ) peaks.add(Peak(freq, b))
            }
        }

        // 2) Fundamentales: se resta la energía esperada de los armónicos de notas más graves
        val fundamentals = mutableListOf<Peak>()
        for (p in peaks) {
            var residual = p.mag
            for (q in fundamentals) {
                val ratio = p.freq / q.freq
                val h = ratio.roundToInt()
                if (h in 2..12 && abs(ratio - h) / h < 0.015f + 0.0025f * h) {
                    residual -= q.mag * HARMONIC_WEIGHT[h]
                }
            }
            if (residual > p.mag * KEEP_FRACTION) fundamentals.add(Peak(p.freq, residual))
        }

        // 3) Energía por nota MIDI
        val energy = HashMap<Int, Float>()
        for (p in fundamentals) {
            val midi = 69 + 12 * log2(p.freq / 440f)
            val rounded = midi.roundToInt()
            if (abs(midi - rounded) < 0.35f) {
                energy[rounded] = (energy[rounded] ?: 0f) + p.mag
            }
        }
        if (energy.isEmpty()) return null

        val maxEnergy = energy.values.max()
        val levels = energy
            .filter { it.value >= maxEnergy * NOTE_THRESHOLD }
            .mapValues { it.value / maxEnergy }

        // 4) Cromagrama normalizado
        val chroma = FloatArray(12)
        for ((note, level) in levels) chroma[note % 12] += level
        val maxChroma = chroma.max()
        for (i in 0 until 12) chroma[i] = chroma[i] / maxChroma

        val bassCandidates = levels.filter { it.value >= BASS_THRESHOLD }
        val bassPc = (if (bassCandidates.isNotEmpty()) bassCandidates.keys.min() else levels.keys.min()) % 12

        return HeardChord(levels, chroma.toList(), bassPc)
    }

    companion object {
        private const val MIN_FREQ = 60f       // ~B1
        private const val MAX_FREQ = 2100f     // ~C7
        private const val PEAK_THRESHOLD = 0.02f
        private const val KEEP_FRACTION = 0.4f
        private const val NOTE_THRESHOLD = 0.12f
        private const val BASS_THRESHOLD = 0.2f

        /** Una nota del acorde cuenta como presente desde este nivel. */
        const val PRESENT_LEVEL = 0.2f

        /** Una nota que no es del acorde solo invalida si llega a este nivel. */
        const val EXTRA_LEVEL = 0.35f

        // Fracción de la fundamental que se espera en cada armónico (índice = número de armónico)
        private val HARMONIC_WEIGHT = floatArrayOf(
            0f, 0f, 1.12f, 0.77f, 0.63f, 0.49f, 0.42f, 0.35f, 0.31f, 0.28f, 0.25f, 0.22f, 0.21f
        )

        /** ¿Lo que se escuchó coincide con el acorde pedido? */
        fun matches(heard: HeardChord, target: Set<Int>, bassPc: Int, requireBass: Boolean): Boolean {
            if (target.any { heard.chroma[it] < PRESENT_LEVEL }) return false           // falta una nota
            if ((0 until 12).any { it !in target && heard.chroma[it] >= EXTRA_LEVEL }) return false // sobra una nota
            return !requireBass || heard.bassPc == bassPc
        }

        /** Clases de nota que se muestran en pantalla como "escuchadas". */
        fun displayedPitchClasses(heard: HeardChord, target: Set<Int>): List<Int> =
            (0 until 12).filter { pc ->
                val level = heard.chroma[pc]
                if (pc in target) level >= PRESENT_LEVEL else level >= EXTRA_LEVEL
            }
    }
}