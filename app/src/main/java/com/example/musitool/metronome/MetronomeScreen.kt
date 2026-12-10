package com.example.musitool.metronome

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.musitool.ui.components.ChipGrid
import kotlin.math.roundToInt

private val AccentColor = Color(0xFFEF6C00)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetronomeScreen(viewModel: MetronomeViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.uiState.collectAsState()

    // Al cambiar de pestaña se detiene
    DisposableEffect(Unit) {
        onDispose { viewModel.stop() }
    }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Metrónomo", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${state.bpm}", fontSize = 72.sp, fontWeight = FontWeight.Bold)
                Text(
                    "BPM · ${tempoName(state.bpm)} · ${state.timeSignature.label}",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                BeatIndicator(state)
            }
        }

        // Ajuste fino del tempo
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(-5, -1, 1, 5).forEach { delta ->
                OutlinedButton(
                    onClick = { viewModel.adjustBpm(delta) },
                    modifier = Modifier.weight(1f)
                ) { Text(if (delta > 0) "+$delta" else "$delta") }
            }
        }
        Slider(
            value = state.bpm.toFloat(),
            onValueChange = { viewModel.setBpm(it.roundToInt()) },
            valueRange = MetronomeViewModel.MIN_BPM.toFloat()..MetronomeViewModel.MAX_BPM.toFloat()
        )

        Button(onClick = viewModel::toggle, modifier = Modifier.fillMaxWidth()) {
            Text(if (state.isPlaying) "Detener" else "Iniciar")
        }

        Text("Compás", style = MaterialTheme.typography.titleSmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeSignature.entries.forEach { signature ->
                FilterChip(
                    selected = state.timeSignature == signature,
                    onClick = { viewModel.setTimeSignature(signature) },
                    label = { Text(signature.label) }
                )
            }
        }

        Text("Ritmo en cada tiempo", style = MaterialTheme.typography.titleSmall)
        ChipGrid(
            items = RhythmPattern.entries,
            columns = 2,
            isSelected = { it == state.pattern },
            label = { it.label },
            onToggle = viewModel::setPattern
        )
        Text(
            state.pattern.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = state.accentFirstBeat, onCheckedChange = viewModel::setAccentFirstBeat)
            Spacer(Modifier.width(12.dp))
            Text("Acentuar el primer tiempo del compás")
        }
    }
}

/** Círculos de los tiempos del compás y puntos de las subdivisiones. */
@Composable
private fun BeatIndicator(state: MetronomeUiState) {
    val inactive = MaterialTheme.colorScheme.surfaceVariant
    val active = MaterialTheme.colorScheme.primary

    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        repeat(state.timeSignature.beats) { beat ->
            val isCurrent = state.isPlaying && beat == state.currentBeat
            val color = when {
                isCurrent && beat == 0 && state.accentFirstBeat -> AccentColor
                isCurrent -> active
                else -> inactive
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(color, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${beat + 1}",
                    fontWeight = FontWeight.Bold,
                    color = if (isCurrent) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        repeat(state.pattern.fractions.size) { sub ->
            val isCurrent = state.isPlaying && sub == state.currentSubdivision
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(if (isCurrent) active else inactive, CircleShape)
            )
        }
    }
}