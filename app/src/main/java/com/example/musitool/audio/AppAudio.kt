package com.example.musitool.audio

/**
 * Ajustes de audio globales de la app.
 * El volumen general multiplica el volumen de cada sonido (acierto, metrónomo, etc.).
 * Por ahora siempre vale 1; más adelante se puede conectar a un control en la interfaz.
 */
object AppAudio {

    @Volatile
    var masterVolume: Float = 1f
        set(value) {
            field = value.coerceIn(0f, 1f)
        }

    /** Volumen final de un sonido: su volumen propio × volumen general. */
    fun effectiveVolume(soundVolume: Float): Float = (soundVolume * masterVolume).coerceIn(0f, 1f)
}