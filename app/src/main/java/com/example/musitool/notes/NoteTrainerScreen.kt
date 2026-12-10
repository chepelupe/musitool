package com.example.musitool.notes

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.musitool.audio.ChordRecognizer
import com.example.musitool.ui.components.ChipGrid
import kotlin.math.roundToInt

private val CorrectColor = Color(0xFF2E7D32)
private val WrongColor = Color(0xFFC62828)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteTrainerScreen(viewModel: NoteTrainerViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    // Acorde que se muestra en el diálogo "Ver" (actual o del historial)
    var dialogChord by remember { mutableStateOf<ChordChoice?>(null) }
    // Mostrar la digitación resumida (MI / MD) en la tarjeta del acorde
    var showFingering by rememberSaveable { mutableStateOf(true) }

    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasMicPermission = granted
        if (granted) viewModel.start()
    }

    DisposableEffect(Unit) {
        onDispose { viewModel.pause() }
    }

    val isNotes = state.mode == TrainerMode.NOTAS

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Entrenador", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        // Notas o acordes
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TrainerMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.mode == mode,
                    onClick = { viewModel.setMode(mode) },
                    label = { Text(mode.label) }
                )
            }
        }

        // Por tiempo o al tocarlo
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AdvanceMode.entries.forEach { advance ->
                FilterChip(
                    selected = state.advanceMode == advance,
                    onClick = { viewModel.setAdvanceMode(advance) },
                    label = { Text(advance.label) }
                )
            }
        }
        Text(
            state.advanceMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Tiempo de práctica de esta sesión
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("⏱ Tiempo de práctica: ", style = MaterialTheme.typography.titleSmall)
            Text(
                formatDuration(state.sessionMs),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                color = if (state.isRunning) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!state.isRunning && state.sessionMs > 0) {
                Text(" (en pausa)", style = MaterialTheme.typography.bodySmall)
            }
        }

        // Tarjeta principal
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (state.mode) {
                    TrainerMode.NOTAS -> NoteDisplay(state)
                    TrainerMode.ACORDES -> ChordDisplay(state, showFingering)
                }

                if (state.usesDetection) {
                    DetectionPanel(state)
                    Text(
                        "${if (isNotes) "Notas correctas" else "Acordes correctos"}: ${state.correctCount}",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "${if (isNotes) "Notas" else "Acordes"} mostrados: ${state.itemsShown}" +
                                if (!state.isRunning && state.hasCurrentItem) " · En pausa" else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        HistorySection(
            state = state,
            onChordClick = { chord ->
                viewModel.pause()
                dialogChord = chord
            }
        )

        // Controles
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    when {
                        state.isRunning -> viewModel.pause()
                        state.usesDetection && !hasMicPermission ->
                            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        else -> viewModel.start()
                    }
                },
                enabled = state.canRun,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    when {
                        state.isRunning -> "Pausar"
                        state.hasCurrentItem -> "Reanudar"
                        else -> "Iniciar"
                    }
                )
            }
            OutlinedButton(
                onClick = viewModel::next,
                enabled = state.canRun,
                modifier = Modifier.weight(1f)
            ) { Text(if (state.usesDetection) "Saltar" else "Siguiente") }
            OutlinedButton(
                onClick = viewModel::reset,
                modifier = Modifier.weight(1f)
            ) { Text("Reiniciar") }
        }

        if (!isNotes) {
            FilledTonalButton(
                onClick = {
                    viewModel.pause()
                    dialogChord = state.currentChord
                },
                enabled = state.currentChord != null,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Ver cómo se toca") }
        }

        state.listenError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (state.usesDetection && !hasMicPermission) {
            Text(
                "Se necesita permiso de micrófono para detectar lo que tocas.",
                color = MaterialTheme.colorScheme.error
            )
        }

        Text("Configuración", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

        if (!state.usesDetection) {
            // ----- Modo por tiempo -----
            Text(
                "Tiempo entre ${if (isNotes) "notas" else "acordes"}: %.1f s".format(state.secondsPerNote)
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = { viewModel.adjustSeconds(-0.5f) }) { Text("−") }
                Slider(
                    value = state.secondsPerNote,
                    onValueChange = viewModel::setSecondsPerNote,
                    valueRange = NoteTrainerViewModel.MIN_SECONDS..NoteTrainerViewModel.MAX_SECONDS,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 8.dp)
                )
                OutlinedButton(onClick = { viewModel.adjustSeconds(0.5f) }) { Text("+") }
            }
            VolumeControl(
                label = "Sonido al cambiar",
                volume = state.changeVolume,
                onVolumeChange = viewModel::setChangeVolume,
                onTest = viewModel::testChangeSound
            )
        } else {
            // ----- Modo por detección -----
            if (!isNotes) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(checked = state.requireBass, onCheckedChange = viewModel::setRequireBass)
                    Spacer(Modifier.width(12.dp))
                    Text("Exigir la inversión correcta (nota más grave)")
                }
            }
            VolumeControl(
                label = "Sonido de acierto",
                volume = state.successVolume,
                onVolumeChange = viewModel::setSuccessVolume,
                onTest = viewModel::testSuccessSound
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = state.showDiagnostics, onCheckedChange = viewModel::setShowDiagnostics)
                Spacer(Modifier.width(12.dp))
                Text("Mostrar diagnóstico")
            }
            Text(
                if (isNotes)
                    "Consejo: toca una sola nota a la vez y déjala sonar. Cuenta cualquier octava " +
                            "(por ejemplo, para Do sirve C3, C4 o C5)."
                else
                    "Consejo: toca el acorde en el registro medio (C3 a C5) y sin pedal. Si tocas solo una " +
                            "nota muy grave, sus armónicos pueden sonar parecido a un acorde mayor.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Nombres
        Text("Nombres de las notas", style = MaterialTheme.typography.titleSmall)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NamingMode.entries.forEach { mode ->
                FilterChip(
                    selected = state.namingMode == mode,
                    onClick = { viewModel.setNamingMode(mode) },
                    label = { Text(mode.label) }
                )
            }
        }
        Text(
            state.namingMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (state.namingMode.isEnharmonic) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = state.showEnharmonic, onCheckedChange = viewModel::setShowEnharmonic)
                Spacer(Modifier.width(12.dp))
                Text("Mostrar los nombres equivalentes debajo")
            }
        }

        // Notación
        Text("Notación", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Notation.entries.forEach { notation ->
                FilterChip(
                    selected = state.notation == notation,
                    onClick = { viewModel.setNotation(notation) },
                    label = { Text(notation.label) }
                )
            }
        }

        if (!isNotes) {
            ChordSettings(
                state = state,
                viewModel = viewModel,
                showFingering = showFingering,
                onShowFingeringChange = { showFingering = it }
            )
        }

        // Notas / fundamentales permitidas
        Text(
            if (isNotes) "Notas que pueden aparecer" else "Fundamentales que pueden aparecer",
            style = MaterialTheme.typography.titleSmall
        )
        Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(onClick = viewModel::selectAll) { Text("Todas") }
            TextButton(onClick = viewModel::selectNaturals) { Text("Naturales") }
            TextButton(onClick = viewModel::selectAccidentals) { Text("Alteradas") }
        }
        ChipGrid(
            items = NoteNames.pitchClasses,
            columns = 3,
            isSelected = { it.index in state.enabledPitchClasses },
            label = { NoteNames.chipLabel(it, state.namingMode, state.notation) },
            onToggle = { viewModel.togglePitchClass(it.index) }
        )

        if (!state.canRun) {
            Text(
                if (isNotes) "Selecciona al menos una nota."
                else "Selecciona al menos una fundamental, un tipo de acorde y una inversión válida " +
                        "(la 3ª inversión solo existe en cuatríadas).",
                color = MaterialTheme.colorScheme.error
            )
        }

        PracticeTotals(state, onReset = viewModel::resetPracticeTotals)
    }

    dialogChord?.let { chord ->
        ChordDetailDialog(
            chord = chord,
            notation = state.notation,
            onDismiss = { dialogChord = null }
        )
    }
}

@Composable
private fun NoteDisplay(state: NoteTrainerUiState) {
    val note = state.currentNote
    Text(
        text = note?.let { NoteNames.format(it.name, state.notation) } ?: "—",
        fontSize = 96.sp,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center
    )
    val alternatives = note?.enharmonics.orEmpty()
    Text(
        text = if (alternatives.isNotEmpty() && state.showEnharmonic)
            alternatives.joinToString(" ") { "= ${NoteNames.format(it, state.notation)}" } else " ",
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center
    )
}

@Composable
private fun ChordDisplay(state: NoteTrainerUiState, showFingering: Boolean) {
    val chord = state.currentChord
    val name = chord?.displayName(state.notation, state.inversionDisplay) ?: "—"
    Text(
        text = name,
        fontSize = when {
            name.length > 10 -> 38.sp
            name.length > 6 -> 52.sp
            else -> 72.sp
        },
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 1
    )

    if (chord != null && state.inversionDisplay == InversionDisplay.TEXTO) {
        Text(
            text = chord.inversion.description,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = chord.type.label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        Text(
            text = chord?.let { "${it.type.label} · ${it.inversion.description}" } ?: " ",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    // Digitación resumida: MI = mano izquierda, MD = mano derecha (de grave a agudo)
    if (chord != null && showFingering) {
        val notes = remember(chord) { ChordVoicings.piano(chord) }
        val left = remember(chord) { PianoFingering.forNotes(notes, Hand.IZQUIERDA).fingers }
        val right = remember(chord) { PianoFingering.forNotes(notes, Hand.DERECHA).fingers }
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Text(
                "MI ${left.joinToString("-")}   ·   MD ${right.joinToString("-")}",
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.titleMedium,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
        }
    }

    val showAlt = chord?.altRootName != null && state.namingMode.isEnharmonic && state.showEnharmonic
    Text(
        text = if (showAlt && chord != null)
            "= ${chord.displayName(state.notation, state.inversionDisplay, useAlternative = true)}" else " ",
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Retroalimentación del micrófono: muestra lo que se escucha, nunca la respuesta. */
@Composable
private fun DetectionPanel(state: NoteTrainerUiState) {
    val isNotes = state.mode == TrainerMode.NOTAS
    when {
        state.detected -> Text(
            "✔ ¡Correcto!",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = CorrectColor
        )
        !state.isListening -> Text(
            if (isNotes) "Presiona Iniciar y toca la nota en tu instrumento."
            else "Presiona Iniciar y toca el acorde en el piano.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        isNotes -> NoteHeardPanel(state)
        else -> ChordHeardPanel(state)
    }
}

@Composable
private fun NoteHeardPanel(state: NoteTrainerUiState) {
    val note = state.currentNote
    val heard = state.heardNote
    if (heard == null || note == null) {
        Text(
            "🎤 Escuchando…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val pitchClass = heard % 12
    val color = if (pitchClass == note.pitchClass) CorrectColor else WrongColor
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Escucho: ", style = MaterialTheme.typography.bodyMedium)
        Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.15f)) {
            Text(
                NoteNames.simpleName(pitchClass, state.notation),
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
    if (state.showDiagnostics) {
        Text(
            "Diagnóstico: ${midiName(heard, state.notation)} · %.1f Hz".format(state.heardFrequency ?: 0f),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ChordHeardPanel(state: NoteTrainerUiState) {
    val chord = state.currentChord
    val heard = state.heard
    if (heard == null || chord == null) {
        Text(
            "🎤 Escuchando…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    val target = chord.tones.map { it.pc }.toSet()
    Text("Escucho:", style = MaterialTheme.typography.bodySmall)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ChordRecognizer.displayedPitchClasses(heard, target).forEach { pc ->
            val color = if (pc in target) CorrectColor else WrongColor
            Surface(shape = RoundedCornerShape(8.dp), color = color.copy(alpha = 0.15f)) {
                Text(
                    heardNoteName(pc, chord, state.notation),
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = color,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
    if (state.requireBass) {
        val bassOk = heard.bassPc == chord.voicedTones.first().pc
        Text(
            "Bajo: ${heardNoteName(heard.bassPc, chord, state.notation)}",
            color = if (bassOk) CorrectColor else WrongColor,
            style = MaterialTheme.typography.bodyMedium
        )
    }
    if (state.showDiagnostics) {
        Text(
            "Diagnóstico: " + heard.notes.joinToString("  ") { midi ->
                "${midiName(midi, state.notation)} ${((heard.levels[midi] ?: 0f) * 100).toInt()}%"
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** Control de volumen de un sonido, con botón para probarlo. */
@Composable
private fun VolumeControl(
    label: String,
    volume: Float,
    onVolumeChange: (Float) -> Unit,
    onTest: () -> Unit
) {
    Text(if (volume > 0f) "$label: ${(volume * 100).roundToInt()} %" else "$label: apagado")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = volume,
            onValueChange = onVolumeChange,
            valueRange = 0f..1f,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        OutlinedButton(onClick = onTest, enabled = volume > 0f) { Text("Probar") }
    }
}

/** Tiempo acumulado de práctica por tipo de ejercicio (se guarda al cerrar la app). */
@Composable
private fun PracticeTotals(state: NoteTrainerUiState, onReset: () -> Unit) {
    var confirmReset by remember { mutableStateOf(false) }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("Tiempo total de práctica", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text("🎵 Notas: ${formatDuration(state.notesPracticeMs)}", fontFamily = FontFamily.Monospace)
            Text("🎹 Acordes: ${formatDuration(state.chordsPracticeMs)}", fontFamily = FontFamily.Monospace)
            Text(
                "Solo cuenta mientras el ejercicio está corriendo (no en pausa).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (confirmReset) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("¿Borrar los totales?", modifier = Modifier.weight(1f))
                    TextButton(onClick = { confirmReset = false }) { Text("No") }
                    TextButton(onClick = {
                        onReset()
                        confirmReset = false
                    }) { Text("Sí, borrar", color = MaterialTheme.colorScheme.error) }
                }
            } else {
                TextButton(onClick = { confirmReset = true }) { Text("Reiniciar totales") }
            }
        }
    }
}

/** Formatea milisegundos como "mm:ss" o "h:mm:ss". */
private fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%02d:%02d".format(minutes, seconds)
}

/** Nombre de una nota MIDI con su octava, ej. 64 -> "E4". */
private fun midiName(midi: Int, notation: Notation): String =
    NoteNames.format(NoteNames.pitchClasses[midi % 12].sharpName, notation) + (midi / 12 - 1)

/** Nombre de una nota escuchada: con la escritura del acorde si pertenece a él. */
private fun heardNoteName(pc: Int, chord: ChordChoice, notation: Notation): String =
    chord.tones.firstOrNull { it.pc == pc }?.let { NoteNames.format(it.name, notation) }
        ?: NoteNames.simpleName(pc, notation)

/** Últimos 2 elementos mostrados. En acordes, cada uno abre su diagrama. */
@Composable
private fun HistorySection(state: NoteTrainerUiState, onChordClick: (ChordChoice) -> Unit) {
    when (state.mode) {
        TrainerMode.NOTAS -> {
            if (state.noteHistory.isEmpty()) return
            Text(
                "Anteriores: " + state.noteHistory.joinToString("  ←  ") {
                    NoteNames.format(it.name, state.notation)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TrainerMode.ACORDES -> {
            if (state.chordHistory.isEmpty()) return
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    "Anteriores (toca uno para ver cómo se toca):",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.chordHistory.forEach { chord ->
                        val label = chord.displayName(state.notation, state.inversionDisplay) +
                                if (state.inversionDisplay == InversionDisplay.TEXTO &&
                                    chord.inversion != Inversion.FUNDAMENTAL
                                ) " (${chord.inversion.chipLabel})" else ""
                        OutlinedButton(
                            onClick = { onChordClick(chord) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(label, maxLines = 1)
                        }
                    }
                    if (state.chordHistory.size < NoteTrainerViewModel.HISTORY_SIZE) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChordSettings(
    state: NoteTrainerUiState,
    viewModel: NoteTrainerViewModel,
    showFingering: Boolean,
    onShowFingeringChange: (Boolean) -> Unit
) {
    val triads = ChordType.entries.filter { it.category == ChordCategory.TRIADA }
    val tetrads = ChordType.entries.filter { it.category == ChordCategory.CUATRIADA }

    Text("Tipos de acorde", style = MaterialTheme.typography.titleSmall)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { viewModel.setChordTypes(triads.toSet()) }) { Text("Tríadas") }
        TextButton(onClick = { viewModel.setChordTypes(tetrads.toSet()) }) { Text("Cuatríadas") }
        TextButton(onClick = { viewModel.setChordTypes(ChordType.entries.toSet()) }) { Text("Todos") }
        TextButton(onClick = { viewModel.setChordTypes(emptySet()) }) { Text("Ninguno") }
    }

    Text(ChordCategory.TRIADA.label, style = MaterialTheme.typography.labelLarge)
    ChipGrid(
        items = triads,
        columns = 2,
        isSelected = { it in state.enabledChordTypes },
        label = { it.label },
        onToggle = viewModel::toggleChordType
    )

    Text(ChordCategory.CUATRIADA.label, style = MaterialTheme.typography.labelLarge)
    ChipGrid(
        items = tetrads,
        columns = 2,
        isSelected = { it in state.enabledChordTypes },
        label = { it.label },
        onToggle = viewModel::toggleChordType
    )

    Text("Inversiones", style = MaterialTheme.typography.titleSmall)
    Row(modifier = Modifier.horizontalScroll(rememberScrollState())) {
        TextButton(onClick = { viewModel.setInversions(setOf(Inversion.FUNDAMENTAL)) }) {
            Text("Solo fundamental")
        }
        TextButton(onClick = {
            viewModel.setInversions(setOf(Inversion.FUNDAMENTAL, Inversion.PRIMERA))
        }) { Text("Fund. + 1ª") }
        TextButton(onClick = { viewModel.setInversions(Inversion.entries.toSet()) }) { Text("Todas") }
    }
    ChipGrid(
        items = Inversion.entries,
        columns = 4,
        isSelected = { it in state.enabledInversions },
        label = { it.chipLabel },
        onToggle = viewModel::toggleInversion
    )
    Text(
        "Puedes combinar varias. La 3ª inversión solo se aplica a las cuatríadas.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Text("Cómo mostrar la inversión", style = MaterialTheme.typography.titleSmall)
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        InversionDisplay.entries.forEach { display ->
            FilterChip(
                selected = state.inversionDisplay == display,
                onClick = { viewModel.setInversionDisplay(display) },
                label = { Text(display.label) }
            )
        }
    }
    Text(
        state.inversionDisplay.description,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = showFingering, onCheckedChange = onShowFingeringChange)
        Spacer(Modifier.width(12.dp))
        Text("Mostrar digitación de piano en la tarjeta (MI / MD)")
    }
    Text(
        "Dedos de la nota más grave a la más aguda: 1 = pulgar … 5 = meñique. " +
                "El detalle está en «Ver cómo se toca».",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = state.practicalNames, onCheckedChange = viewModel::setPracticalNames)
        Spacer(Modifier.width(12.dp))
        Text("Nombres de acorde usuales")
    }
    Text(
        if (state.practicalNames)
            "Usa los nombres más comunes (B♭m en lugar de A♯m, A♭ en lugar de G♯) y escribe el bajo " +
                    "con su nombre práctico (Cdim7/A en lugar de Cdim7/B♭♭). Aplica a los acordes nuevos."
        else
            "La fundamental sigue la opción de nombres elegida y el bajo se escribe con su nombre " +
                    "teórico (puede salir E♯, B♭♭, etc.).",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}