package com.example.musitool.metronome

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MetronomeUiState(
    val bpm: Int = 100,
    val timeSignature: TimeSignature = TimeSignature.CUATRO_CUARTOS,
    val pattern: RhythmPattern = RhythmPattern.NEGRAS,
    val accentFirstBeat: Boolean = true,
    val isPlaying: Boolean = false,
    val currentBeat: Int = -1,
    val currentSubdivision: Int = -1
)

class MetronomeViewModel : ViewModel() {

    private val engine = MetronomeEngine()

    private val _uiState = MutableStateFlow(MetronomeUiState())
    val uiState: StateFlow<MetronomeUiState> = _uiState.asStateFlow()

    private var playJob: Job? = null

    fun toggle() {
        if (_uiState.value.isPlaying) stop() else start()
    }

    fun start() {
        if (playJob?.isActive == true) return
        applySettings()
        _uiState.update { it.copy(isPlaying = true) }
        playJob = viewModelScope.launch {
            try {
                engine.ticks().collect { tick ->
                    _uiState.update {
                        it.copy(currentBeat = tick.beat, currentSubdivision = tick.subdivision)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update { it.copy(isPlaying = false, currentBeat = -1, currentSubdivision = -1) }
            }
        }
    }

    fun stop() {
        playJob?.cancel()
        playJob = null
        _uiState.update { it.copy(isPlaying = false, currentBeat = -1, currentSubdivision = -1) }
    }

    fun setBpm(value: Int) {
        val bpm = value.coerceIn(MIN_BPM, MAX_BPM)
        _uiState.update { it.copy(bpm = bpm) }
        engine.bpm = bpm
    }

    fun adjustBpm(delta: Int) = setBpm(_uiState.value.bpm + delta)

    fun setTimeSignature(signature: TimeSignature) {
        _uiState.update { it.copy(timeSignature = signature) }
        engine.beatsPerBar = signature.beats
    }

    fun setPattern(pattern: RhythmPattern) {
        _uiState.update { it.copy(pattern = pattern) }
        engine.pattern = pattern
    }

    fun setAccentFirstBeat(accent: Boolean) {
        _uiState.update { it.copy(accentFirstBeat = accent) }
        engine.accentFirstBeat = accent
    }

    private fun applySettings() {
        val state = _uiState.value
        engine.bpm = state.bpm
        engine.beatsPerBar = state.timeSignature.beats
        engine.pattern = state.pattern
        engine.accentFirstBeat = state.accentFirstBeat
    }

    override fun onCleared() {
        playJob?.cancel()
        super.onCleared()
    }

    companion object {
        const val MIN_BPM = 30
        const val MAX_BPM = 240
    }
}

/** Nombre aproximado del tempo (indicaciones italianas). */
fun tempoName(bpm: Int): String = when {
    bpm < 60 -> "Largo"
    bpm < 76 -> "Adagio"
    bpm < 108 -> "Andante"
    bpm < 120 -> "Moderato"
    bpm < 168 -> "Allegro"
    else -> "Presto"
}