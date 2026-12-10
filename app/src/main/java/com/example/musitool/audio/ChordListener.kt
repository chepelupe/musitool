package com.example.musitool.audio

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.isActive
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Escucha el micrófono y emite lo que oye ~10 veces por segundo.
 * Usa una ventana deslizante de 16384 muestras (~0.37 s) que avanza 4096 muestras (~0.09 s).
 * Emite null cuando hay silencio.
 */
class ChordListener(
    private val sampleRate: Int = 44100,
    private val windowSize: Int = 16384,
    private val hopSize: Int = 4096,
    private val minLevel: Float = 0.005f
) {

    @SuppressLint("MissingPermission")
    fun heardChords(): Flow<HeardChord?> = flow {
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            max(minBuffer, hopSize * 4)
        )
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("No se pudo acceder al micrófono")
        }

        val samples = FloatArray(windowSize)
        val hop = ShortArray(hopSize)
        val recognizer = ChordRecognizer(sampleRate, windowSize)

        record.startRecording()
        try {
            while (currentCoroutineContext().isActive) {
                var read = 0
                while (read < hopSize) {
                    val result = record.read(hop, read, hopSize - read)
                    if (result < 0) throw IllegalStateException("Error al leer el micrófono ($result)")
                    read += result
                }

                // Desliza la ventana y agrega las muestras nuevas al final
                System.arraycopy(samples, hopSize, samples, 0, windowSize - hopSize)
                var sumSquares = 0.0
                for (i in 0 until hopSize) {
                    val value = hop[i] / 32768f
                    samples[windowSize - hopSize + i] = value
                    sumSquares += value * value
                }
                val rms = sqrt(sumSquares / hopSize).toFloat()

                emit(if (rms >= minLevel) recognizer.analyze(samples) else null)
            }
        } finally {
            runCatching { record.stop() }
            record.release()
        }
    }.flowOn(Dispatchers.Default)
}