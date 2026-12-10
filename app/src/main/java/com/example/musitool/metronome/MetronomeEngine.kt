package com.example.musitool.metronome

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

enum class TimeSignature(val label: String, val beats: Int) {
    DOS_CUARTOS("2/4", 2),
    TRES_CUARTOS("3/4", 3),
    CUATRO_CUARTOS("4/4", 4)
}

/** Figura rítmica dentro de cada tiempo: posición de cada golpe como fracción del tiempo. */
enum class RhythmPattern(val label: String, val description: String, val fractions: List<Double>) {
    NEGRAS("Negras", "Un golpe por tiempo.", listOf(0.0)),
    CORCHEAS("Corcheas", "Dos golpes iguales por tiempo.", listOf(0.0, 0.5)),
    TRESILLOS("Tresillos", "Tres golpes iguales por tiempo.", listOf(0.0, 1.0 / 3, 2.0 / 3)),
    SEMICORCHEAS("Semicorcheas", "Cuatro golpes iguales por tiempo.", listOf(0.0, 0.25, 0.5, 0.75)),
    GALOPE("Galope", "Una corchea y dos semicorcheas.", listOf(0.0, 0.5, 0.75)),
    GALOPE_INVERTIDO("Galope invertido", "Dos semicorcheas y una corchea.", listOf(0.0, 0.25, 0.5)),
    SINCOPA("Síncopa", "Semicorchea, corchea y semicorchea.", listOf(0.0, 0.25, 0.75)),
    PUNTILLO("Puntillo", "Corchea con puntillo y semicorchea.", listOf(0.0, 0.75)),
    SHUFFLE("Shuffle", "Tresillo sin la nota de en medio (swing).", listOf(0.0, 2.0 / 3))
}

data class MetronomeTick(val beat: Int, val subdivision: Int)

/**
 * Genera los clics con AudioTrack contando muestras de audio,
 * por lo que el tempo es exacto y no se desfasa con el tiempo.
 */
class MetronomeEngine(private val sampleRate: Int = 44100) {

    // Se pueden cambiar mientras suena; se aplican en el siguiente golpe
    @Volatile var bpm: Int = 100
    @Volatile var beatsPerBar: Int = 4
    @Volatile var pattern: RhythmPattern = RhythmPattern.NEGRAS
    @Volatile var accentFirstBeat: Boolean = true

    fun ticks(): Flow<MetronomeTick> = flow {
        val minBuffer = AudioTrack.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(max(minBuffer, CHUNK * 4))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()

        val chunk = ShortArray(CHUNK)
        val clickLength = (sampleRate * CLICK_SECONDS).toInt()
        var samplesUntilNext = 0.0
        var beat = 0
        var sub = 0
        var clickRemaining = 0
        var clickPhase = 0.0
        var clickFreq = 0.0
        var clickVolume = 0.0

        track.play()
        try {
            while (currentCoroutineContext().isActive) {
                var tick: MetronomeTick? = null

                for (i in chunk.indices) {
                    if (samplesUntilNext <= 0.0) {
                        val fractions = pattern.fractions
                        val currentSub = sub.coerceAtMost(fractions.size - 1)
                        val currentBeat = beat % beatsPerBar

                        // Tono del clic: acento, tiempo o subdivisión
                        when {
                            currentSub == 0 && currentBeat == 0 && accentFirstBeat -> {
                                clickFreq = 1760.0; clickVolume = 0.9
                            }
                            currentSub == 0 -> {
                                clickFreq = 1175.0; clickVolume = 0.7
                            }
                            else -> {
                                clickFreq = 880.0; clickVolume = 0.4
                            }
                        }
                        clickRemaining = clickLength
                        clickPhase = 0.0
                        tick = MetronomeTick(currentBeat, currentSub)

                        // Programa el siguiente golpe con el tempo actual
                        val samplesPerBeat = sampleRate * 60.0 / bpm
                        val nextSub = currentSub + 1
                        if (nextSub < fractions.size) {
                            samplesUntilNext += (fractions[nextSub] - fractions[currentSub]) * samplesPerBeat
                            sub = nextSub
                            beat = currentBeat
                        } else {
                            samplesUntilNext += (1.0 - fractions[currentSub]) * samplesPerBeat
                            sub = 0
                            beat = (currentBeat + 1) % beatsPerBar
                        }
                    }

                    var value = 0.0
                    if (clickRemaining > 0) {
                        val envelope = clickRemaining.toDouble() / clickLength
                        value = sin(2 * PI * clickPhase) * clickVolume * envelope * envelope
                        clickPhase += clickFreq / sampleRate
                        clickRemaining--
                    }
                    chunk[i] = (value * Short.MAX_VALUE).toInt().toShort()
                    samplesUntilNext -= 1.0
                }

                tick?.let { emit(it) }
                track.write(chunk, 0, chunk.size) // bloquea hasta que hay espacio: marca el ritmo
            }
        } finally {
            runCatching { track.stop() }
            track.release()
        }
    }.flowOn(Dispatchers.Default).conflate()

    companion object {
        private const val CHUNK = 256
        private const val CLICK_SECONDS = 0.03
    }
}