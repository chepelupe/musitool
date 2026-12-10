package com.example.musitool.notes

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.musitool.audio.AppAudio
import com.example.musitool.audio.ChordListener
import com.example.musitool.audio.ChordRecognizer
import com.example.musitool.audio.HeardChord
import com.example.musitool.audio.MicrophonePitchSource
import com.example.musitool.audio.PitchReading
import com.example.musitool.audio.ShortSound
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.log2
import kotlin.math.roundToInt

/** Cómo se pasa a la siguiente nota o acorde. */
enum class AdvanceMode(val label: String, val description: String) {
    TIEMPO("Por tiempo", "Cambia cuando termina el temporizador."),
    DETECCION(
        "Al tocarlo",
        "La app escucha con el micrófono y pasa a la siguiente cuando tocas la nota o el acorde correcto."
    )
}

data class NoteTrainerUiState(
    val mode: TrainerMode = TrainerMode.NOTAS,
    val secondsPerNote: Float = 3f,
    val namingMode: NamingMode = NamingMode.SOSTENIDOS,
    val notation: Notation = Notation.AMERICANA,
    val showEnharmonic: Boolean = true,
    val enabledPitchClasses: Set<Int> = (0..11).toSet(),
    val enabledChordTypes: Set<ChordType> = setOf(ChordType.MAYOR, ChordType.MENOR),
    val enabledInversions: Set<Inversion> = setOf(Inversion.FUNDAMENTAL),
    val inversionDisplay: InversionDisplay = InversionDisplay.CIFRADO,
    val practicalNames: Boolean = true,
    // Sonidos (0 = apagado)
    val successVolume: Float = 0.7f,      // al acertar (modo detección)
    val changeVolume: Float = 0.5f,       // al cambiar de nota/acorde (modo por tiempo)
    // Detección por micrófono
    val advanceMode: AdvanceMode = AdvanceMode.TIEMPO,
    val requireBass: Boolean = true,
    val showDiagnostics: Boolean = false,
    val isListening: Boolean = false,
    val heard: HeardChord? = null,        // lo escuchado en modo acordes
    val heardNote: Int? = null,           // nota MIDI escuchada en modo notas
    val heardFrequency: Float? = null,
    val detected: Boolean = false,        // se acaba de acertar
    val correctCount: Int = 0,
    val listenError: String? = null,
    // Tiempo de práctica (milisegundos)
    val sessionMs: Long = 0L,
    val notesPracticeMs: Long = 0L,
    val chordsPracticeMs: Long = 0L,
    // Estado general
    val isRunning: Boolean = false,
    val currentNote: NoteChoice? = null,
    val currentChord: ChordChoice? = null,
    val noteHistory: List<NoteChoice> = emptyList(),    // más reciente primero
    val chordHistory: List<ChordChoice> = emptyList(),  // más reciente primero
    val progress: Float = 0f,
    val itemsShown: Int = 0
) {
    val canRun: Boolean
        get() = when (mode) {
            TrainerMode.NOTAS -> enabledPitchClasses.isNotEmpty()
            TrainerMode.ACORDES -> ChordGenerator.isPossible(
                enabledPitchClasses, enabledChordTypes, enabledInversions
            )
        }

    val hasCurrentItem: Boolean
        get() = when (mode) {
            TrainerMode.NOTAS -> currentNote != null
            TrainerMode.ACORDES -> currentChord != null
        }

    val usesDetection: Boolean
        get() = advanceMode == AdvanceMode.DETECCION
}

class NoteTrainerViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(NoteTrainerUiState())
    val uiState: StateFlow<NoteTrainerUiState> = _uiState.asStateFlow()

    private var timerJob: Job? = null
    private var listenJob: Job? = null
    private var clockJob: Job? = null

    private val chordListener = ChordListener()
    private val pitchSource = MicrophonePitchSource()
    private val successSound = ShortSound.success()
    private val changeSound = ShortSound.change()

    private var evidence = 0f        // "puntos" acumulados de que la respuesta correcta está sonando
    private var armed = false        // se exige un instante sin acierto antes de aceptar la siguiente
    private var successTime = 0L
    private var lastHeardTime = 0L

    // Los totales de práctica se guardan en el teléfono para no perderlos al cerrar la app
    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    init {
        _uiState.update {
            it.copy(
                notesPracticeMs = prefs.getLong(KEY_NOTES_MS, 0L),
                chordsPracticeMs = prefs.getLong(KEY_CHORDS_MS, 0L)
            )
        }
    }

    // ---------- Iniciar / pausar ----------

    /** Inicia o reanuda. Si hay una nota/acorde en pantalla, se conserva. */
    fun start() {
        if (_uiState.value.usesDetection) {
            startListening()
        } else {
            if (timerJob?.isActive != true) launchTimer(keepCurrent = _uiState.value.hasCurrentItem)
        }
        if (_uiState.value.isRunning) startClock()
    }

    fun pause() {
        timerJob?.cancel()
        timerJob = null
        listenJob?.cancel()
        listenJob = null
        stopClock()
        _uiState.update {
            it.copy(isRunning = false, isListening = false, heard = null, heardNote = null, heardFrequency = null)
        }
    }

    /** Pasa a la siguiente nota/acorde manualmente. */
    fun next() {
        val state = _uiState.value
        if (state.usesDetection) {
            showNext()
            resetDetection()
            return
        }
        val wasRunning = state.isRunning
        timerJob?.cancel()
        timerJob = null
        if (wasRunning) launchTimer(keepCurrent = false) else showNext()
    }

    fun reset() {
        pause()
        resetDetection()
        _uiState.update {
            it.copy(
                currentNote = null, currentChord = null,
                noteHistory = emptyList(), chordHistory = emptyList(),
                progress = 0f, itemsShown = 0, correctCount = 0, sessionMs = 0L
            )
        }
    }

    // ---------- Modo por tiempo ----------

    private fun launchTimer(keepCurrent: Boolean) {
        if (!_uiState.value.canRun) return
        _uiState.update { it.copy(isRunning = true) }
        timerJob = viewModelScope.launch {
            var keep = keepCurrent
            while (isActive) {
                if (!keep) {
                    showNext()
                    playChangeSound()
                }
                val durationMs = (_uiState.value.secondsPerNote * 1000).toLong()
                val alreadyElapsed = if (keep) (_uiState.value.progress * durationMs).toLong() else 0L
                keep = false
                val startTime = SystemClock.elapsedRealtime() - alreadyElapsed
                while (true) {
                    val elapsed = SystemClock.elapsedRealtime() - startTime
                    if (elapsed >= durationMs) break
                    _uiState.update { it.copy(progress = elapsed.toFloat() / durationMs) }
                    delay(TICK_MS)
                }
            }
        }
    }

    // ---------- Modo por detección ----------

    private fun startListening() {
        if (listenJob?.isActive == true) return
        if (!_uiState.value.canRun) return
        if (!_uiState.value.hasCurrentItem) showNext()
        resetDetection()

        _uiState.update { it.copy(isRunning = true, isListening = true, listenError = null) }
        val mode = _uiState.value.mode
        listenJob = viewModelScope.launch {
            try {
                when (mode) {
                    TrainerMode.NOTAS -> pitchSource.pitchFlow().collect { reading -> onPitch(reading) }
                    TrainerMode.ACORDES -> chordListener.heardChords().collect { heard -> onHeard(heard) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stopClock()
                _uiState.update {
                    it.copy(
                        isRunning = false, isListening = false, heard = null, heardNote = null,
                        listenError = e.message ?: "No se pudo usar el micrófono"
                    )
                }
            }
        }
    }

    private fun resetDetection() {
        evidence = 0f
        armed = false
        _uiState.update { it.copy(detected = false) }
    }

    /** Modo acordes: análisis del micrófono. */
    private fun onHeard(heard: HeardChord?) {
        val chord = _uiState.value.currentChord ?: return
        val now = SystemClock.elapsedRealtime()

        // Lo escuchado se mantiene un momento en pantalla aunque el sonido baje
        if (heard != null) {
            lastHeardTime = now
            _uiState.update { it.copy(heard = heard) }
        } else if (now - lastHeardTime > HOLD_DISPLAY_MS) {
            _uiState.update { it.copy(heard = null) }
        }

        if (handleSuccessPause(now)) return
        if (heard == null) {
            armed = true      // el silencio no cuenta en contra
            return
        }

        val target = chord.tones.map { it.pc }.toSet()
        val bassPc = chord.voicedTones.first().pc
        evaluate(ChordRecognizer.matches(heard, target, bassPc, _uiState.value.requireBass), now)
    }

    /** Modo notas: lectura de tono (YIN), igual que el afinador. */
    private fun onPitch(reading: PitchReading) {
        val note = _uiState.value.currentNote ?: return
        val now = SystemClock.elapsedRealtime()
        val frequency = reading.frequency
        val midiExact = if (frequency in MIN_NOTE_FREQ..MAX_NOTE_FREQ) 69 + 12 * log2(frequency / 440f) else null

        if (midiExact != null) {
            lastHeardTime = now
            _uiState.update { it.copy(heardNote = midiExact.roundToInt(), heardFrequency = frequency) }
        } else if (now - lastHeardTime > HOLD_DISPLAY_MS) {
            _uiState.update { it.copy(heardNote = null, heardFrequency = null) }
        }

        if (handleSuccessPause(now)) return
        if (midiExact == null) {
            armed = true
            return
        }

        val rounded = midiExact.roundToInt()
        val cents = (midiExact - rounded) * 100
        val pitchClass = ((rounded % 12) + 12) % 12
        evaluate(pitchClass == note.pitchClass && abs(cents) <= MAX_CENTS_OFF, now)
    }

    /** Tras un acierto se muestra "¡Correcto!" un momento y luego la siguiente. */
    private fun handleSuccessPause(now: Long): Boolean {
        if (!_uiState.value.detected) return false
        if (now - successTime >= SUCCESS_PAUSE_MS) {
            showNext()
            resetDetection()
        }
        return true
    }

    private fun evaluate(match: Boolean, now: Long) {
        if (!match) {
            armed = true
            evidence = (evidence - MISS_PENALTY).coerceAtLeast(0f)
            return
        }
        if (!armed) return

        evidence += 1f
        if (evidence >= EVIDENCE_NEEDED) {
            successTime = now
            _uiState.update { it.copy(detected = true, correctCount = it.correctCount + 1) }
            playSuccessSound()
        }
    }

    // ---------- Sonidos ----------

    fun setSuccessVolume(volume: Float) = _uiState.update { it.copy(successVolume = roundVolume(volume)) }

    fun setChangeVolume(volume: Float) = _uiState.update { it.copy(changeVolume = roundVolume(volume)) }

    fun testSuccessSound() = playSuccessSound()

    fun testChangeSound() = playChangeSound()

    private fun playSuccessSound() {
        successSound.play(AppAudio.effectiveVolume(_uiState.value.successVolume))
    }

    private fun playChangeSound() {
        changeSound.play(AppAudio.effectiveVolume(_uiState.value.changeVolume))
    }

    private fun roundVolume(volume: Float) = ((volume * 20).roundToInt() / 20f).coerceIn(0f, 1f) // pasos de 5 %

    // ---------- Tiempo de práctica ----------

    /** Cuenta el tiempo solo mientras el ejercicio está corriendo. */
    private fun startClock() {
        if (clockJob?.isActive == true) return
        clockJob = viewModelScope.launch {
            var last = SystemClock.elapsedRealtime()
            var sinceSave = 0L
            while (isActive) {
                delay(CLOCK_TICK_MS)
                val now = SystemClock.elapsedRealtime()
                val delta = now - last
                last = now
                addPracticeTime(delta)
                sinceSave += delta
                if (sinceSave >= SAVE_EVERY_MS) {
                    savePracticeTotals()
                    sinceSave = 0L
                }
            }
        }
    }

    private fun stopClock() {
        if (clockJob == null) return
        clockJob?.cancel()
        clockJob = null
        savePracticeTotals()
    }

    private fun addPracticeTime(delta: Long) {
        _uiState.update {
            when (it.mode) {
                TrainerMode.NOTAS -> it.copy(sessionMs = it.sessionMs + delta, notesPracticeMs = it.notesPracticeMs + delta)
                TrainerMode.ACORDES -> it.copy(sessionMs = it.sessionMs + delta, chordsPracticeMs = it.chordsPracticeMs + delta)
            }
        }
    }

    private fun savePracticeTotals() {
        val state = _uiState.value
        prefs.edit()
            .putLong(KEY_NOTES_MS, state.notesPracticeMs)
            .putLong(KEY_CHORDS_MS, state.chordsPracticeMs)
            .apply()
    }

    fun resetPracticeTotals() {
        _uiState.update { it.copy(notesPracticeMs = 0L, chordsPracticeMs = 0L) }
        savePracticeTotals()
    }

    // ---------- Configuración general ----------

    fun setMode(mode: TrainerMode) {
        if (mode == _uiState.value.mode) return
        pause()
        resetDetection()
        _uiState.update {
            it.copy(
                mode = mode, currentNote = null, currentChord = null,
                noteHistory = emptyList(), chordHistory = emptyList(),
                progress = 0f, itemsShown = 0, correctCount = 0
            )
        }
    }

    fun setAdvanceMode(mode: AdvanceMode) {
        if (mode == _uiState.value.advanceMode) return
        pause()
        resetDetection()
        _uiState.update { it.copy(advanceMode = mode, progress = 0f) }
    }

    fun setRequireBass(require: Boolean) {
        evidence = 0f
        _uiState.update { it.copy(requireBass = require) }
    }

    fun setShowDiagnostics(show: Boolean) = _uiState.update { it.copy(showDiagnostics = show) }

    fun setSecondsPerNote(value: Float) {
        val rounded = ((value * 2).roundToInt() / 2f).coerceIn(MIN_SECONDS, MAX_SECONDS)
        _uiState.update { it.copy(secondsPerNote = rounded) }
    }

    fun adjustSeconds(delta: Float) = setSecondsPerNote(_uiState.value.secondsPerNote + delta)

    fun setNamingMode(mode: NamingMode) = _uiState.update { it.copy(namingMode = mode) }

    fun setNotation(notation: Notation) = _uiState.update { it.copy(notation = notation) }

    fun setShowEnharmonic(show: Boolean) = _uiState.update { it.copy(showEnharmonic = show) }

    // ---------- Notas / fundamentales ----------

    fun togglePitchClass(index: Int) {
        _uiState.update { state ->
            val enabled = if (index in state.enabledPitchClasses) state.enabledPitchClasses - index
            else state.enabledPitchClasses + index
            state.copy(enabledPitchClasses = enabled)
        }
        pauseIfInvalid()
    }

    fun selectAll() = _uiState.update { it.copy(enabledPitchClasses = (0..11).toSet()) }

    fun selectNaturals() {
        _uiState.update { it.copy(enabledPitchClasses = NoteNames.naturalIndices) }
    }

    fun selectAccidentals() {
        _uiState.update { it.copy(enabledPitchClasses = NoteNames.accidentalIndices) }
    }

    // ---------- Acordes ----------

    fun toggleChordType(type: ChordType) {
        _uiState.update { state ->
            val types = if (type in state.enabledChordTypes) state.enabledChordTypes - type
            else state.enabledChordTypes + type
            state.copy(enabledChordTypes = types)
        }
        pauseIfInvalid()
    }

    fun setChordTypes(types: Set<ChordType>) {
        _uiState.update { it.copy(enabledChordTypes = types) }
        pauseIfInvalid()
    }

    fun toggleInversion(inversion: Inversion) {
        _uiState.update { state ->
            val inversions = if (inversion in state.enabledInversions) state.enabledInversions - inversion
            else state.enabledInversions + inversion
            state.copy(enabledInversions = inversions)
        }
        pauseIfInvalid()
    }

    fun setInversions(inversions: Set<Inversion>) {
        _uiState.update { it.copy(enabledInversions = inversions) }
        pauseIfInvalid()
    }

    fun setInversionDisplay(display: InversionDisplay) =
        _uiState.update { it.copy(inversionDisplay = display) }

    fun setPracticalNames(enabled: Boolean) = _uiState.update { it.copy(practicalNames = enabled) }

    // ---------- Lógica interna ----------

    private fun pauseIfInvalid() {
        if (!_uiState.value.canRun) pause()
    }

    private fun showNext() {
        when (_uiState.value.mode) {
            TrainerMode.NOTAS -> showNextNote()
            TrainerMode.ACORDES -> showNextChord()
        }
    }

    private fun showNextNote() {
        val state = _uiState.value
        val choices = NoteNames.choicesFor(state.enabledPitchClasses, state.namingMode)
        if (choices.isEmpty()) {
            pause()
            return
        }
        val previous = state.currentNote
        val candidates = when {
            previous == null -> choices
            state.enabledPitchClasses.size > 1 -> choices.filter { it.pitchClass != previous.pitchClass }
            choices.size > 1 -> choices.filter { it.name != previous.name }
            else -> choices
        }.ifEmpty { choices }

        val next = candidates.random()
        _uiState.update {
            it.copy(
                currentNote = next,
                noteHistory = (listOfNotNull(it.currentNote) + it.noteHistory).take(HISTORY_SIZE),
                progress = 0f,
                itemsShown = it.itemsShown + 1
            )
        }
    }

    private fun showNextChord() {
        val state = _uiState.value
        val chord = ChordGenerator.random(
            roots = state.enabledPitchClasses,
            namingMode = state.namingMode,
            types = state.enabledChordTypes,
            inversions = state.enabledInversions,
            practicalNames = state.practicalNames,
            previous = state.currentChord
        )
        if (chord == null) {
            pause()
            return
        }
        _uiState.update {
            it.copy(
                currentChord = chord,
                chordHistory = (listOfNotNull(it.currentChord) + it.chordHistory).take(HISTORY_SIZE),
                progress = 0f,
                itemsShown = it.itemsShown + 1
            )
        }
    }

    override fun onCleared() {
        timerJob?.cancel()
        listenJob?.cancel()
        stopClock()
        successSound.release()
        changeSound.release()
        super.onCleared()
    }

    companion object {
        const val MIN_SECONDS = 0.5f
        const val MAX_SECONDS = 30f
        const val HISTORY_SIZE = 2
        private const val TICK_MS = 50L
        private const val EVIDENCE_NEEDED = 3f     // ~3 análisis correctos (~0.3 s estable)
        private const val MISS_PENALTY = 0.5f      // un análisis incorrecto solo resta medio punto
        private const val HOLD_DISPLAY_MS = 600L   // tiempo que se mantiene lo escuchado en pantalla
        private const val SUCCESS_PAUSE_MS = 1500L
        private const val MAX_CENTS_OFF = 40f      // tolerancia de afinación al detectar una nota
        private const val MIN_NOTE_FREQ = 27.5f    // A0
        private const val MAX_NOTE_FREQ = 4200f    // ~C8
        private const val CLOCK_TICK_MS = 1000L
        private const val SAVE_EVERY_MS = 5000L
        private const val PREFS_NAME = "musitool_practica"
        private const val KEY_NOTES_MS = "tiempo_notas_ms"
        private const val KEY_CHORDS_MS = "tiempo_acordes_ms"
    }
}