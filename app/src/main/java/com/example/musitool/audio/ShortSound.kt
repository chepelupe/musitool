package com.example.musitool.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Sonido corto generado por código (no necesita archivos de audio).
 * Usa ShortSound.success() para el sonido de acierto y ShortSound.change() para el de cambio.
 */
class ShortSound private constructor(
    private val pcm: ShortArray,
    private val sampleRate: Int
) {

    private var track: AudioTrack? = null

    /** Reproduce el sonido. volume va de 0 (silencio) a 1 (máximo). */
    fun play(volume: Float) {
        if (volume <= 0f) return
        val t = track ?: createTrack()?.also { track = it } ?: return
        runCatching {
            t.stop()
            t.reloadStaticData()
            t.setVolume(volume.coerceIn(0f, 1f))
            t.play()
        }
    }

    fun release() {
        track?.release()
        track = null
    }

    private fun createTrack(): AudioTrack? = runCatching {
        val newTrack = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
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
            .setBufferSizeInBytes(pcm.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        newTrack.write(pcm, 0, pcm.size)
        newTrack
    }.getOrNull()

    /** Una nota del sonido: frecuencia, inicio, duración, velocidad de caída y volumen. */
    private class Tone(
        val freq: Double,
        val start: Double,
        val length: Double,
        val decay: Double,
        val gain: Double
    )

    companion object {

        /**
         * Acierto: dos campanitas ascendentes (D7 y G7).
         * Son notas muy agudas para que el micrófono no las confunda con la siguiente nota o acorde.
         */
        fun success(sampleRate: Int = 44100) = ShortSound(
            synth(
                sampleRate, 0.5,
                listOf(
                    Tone(2349.3, 0.00, 0.30, 9.0, 0.45),
                    Tone(3136.0, 0.09, 0.35, 9.0, 0.45)
                )
            ),
            sampleRate
        )

        /** Cambio: un "tic" corto y seco, tipo bloque de madera. */
        fun change(sampleRate: Int = 44100) = ShortSound(
            synth(
                sampleRate, 0.12,
                listOf(
                    Tone(1568.0, 0.0, 0.10, 45.0, 0.55),
                    Tone(2637.0, 0.0, 0.06, 70.0, 0.25)
                )
            ),
            sampleRate
        )

        private fun synth(sampleRate: Int, seconds: Double, tones: List<Tone>): ShortArray {
            val total = (sampleRate * seconds).toInt()
            val samples = ShortArray(total)
            for (i in 0 until total) {
                val t = i.toDouble() / sampleRate
                var value = 0.0
                for (tone in tones) {
                    val local = t - tone.start
                    if (local < 0 || local > tone.length) continue
                    val attack = (local / 0.003).coerceAtMost(1.0)   // 3 ms de ataque
                    value += sin(2 * PI * tone.freq * local) * attack * exp(-local * tone.decay) * tone.gain
                }
                samples[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
            }
            return samples
        }
    }
}