package com.example.musitool.notes

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.min

private val ToneColor = Color(0xFF42A5F5)
private val BassColor = Color(0xFFEF6C00)

private val WHITE_PCS = listOf(0, 2, 4, 5, 7, 9, 11)
// Tecla negra (pc) -> índice de la tecla blanca que tiene a su izquierda
private val BLACK_KEYS = listOf(1 to 0, 3 to 1, 6 to 3, 8 to 4, 10 to 5)

private val FINGER_NAMES = mapOf(1 to "pulgar", 2 to "índice", 3 to "medio", 4 to "anular", 5 to "meñique")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChordDetailDialog(chord: ChordChoice, notation: Notation, onDismiss: () -> Unit) {
    var instrument by remember { mutableIntStateOf(0) } // 0 = piano, 1 = guitarra
    var hand by remember { mutableStateOf(Hand.DERECHA) }
    val pianoNotes = remember(chord) { ChordVoicings.piano(chord) }
    val guitarVoicing = remember(chord) { ChordVoicings.guitar(chord) }
    val fingering = remember(chord, hand) { PianoFingering.forNotes(pianoNotes, hand) }
    val hasUnusual = chord.voicedTones.any { NoteNames.isUnusual(it.name) }

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
        title = { Text(chord.symbol(notation), fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("${chord.type.label} · ${chord.inversion.description}")
                Text(
                    "Notas (de grave a agudo): " +
                            chord.voicedTones.joinToString(" – ") { tone ->
                                val name = NoteNames.format(tone.name, notation)
                                if (NoteNames.isUnusual(tone.name))
                                    "$name (= ${NoteNames.simpleName(tone.pc, notation)})"
                                else name
                            }
                )
                if (hasUnusual) {
                    Text(
                        "♯♯ = doble sostenido (sube 2 semitonos) · ♭♭ = doble bemol (baja 2 semitonos). " +
                                "Se escriben así para respetar la letra que le toca a cada nota del acorde.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = instrument == 0,
                        onClick = { instrument = 0 },
                        label = { Text("Piano") }
                    )
                    FilterChip(
                        selected = instrument == 1,
                        onClick = { instrument = 1 },
                        label = { Text("Guitarra") }
                    )
                }

                if (instrument == 0) {
                    // Mano para la digitación
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Hand.entries.forEach { h ->
                            FilterChip(
                                selected = hand == h,
                                onClick = { hand = h },
                                label = { Text(h.label) }
                            )
                        }
                    }
                    PianoKeyboard(
                        notes = pianoNotes,
                        fingers = fingering.fingers,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                    )
                    FingeringText(chord, fingering, hand, notation)
                } else if (guitarVoicing != null) {
                    GuitarChordDiagram(
                        voicing = guitarVoicing,
                        noteNames = ChordVoicings.guitarNoteNames(chord, guitarVoicing, notation),
                        modifier = Modifier
                            .width(220.dp)
                            .align(Alignment.CenterHorizontally)
                    )
                } else {
                    Text("No se encontró una posición cómoda para este acorde en guitarra.")
                }

                Text(
                    "Naranja: nota del bajo · Azul: resto del acorde",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}

/** Explicación de la digitación: qué dedo va en cada nota. */
@Composable
private fun FingeringText(chord: ChordChoice, fingering: Fingering, hand: Hand, notation: Notation) {
    val tones = chord.voicedTones
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Digitación (${hand.label.lowercase()})", fontWeight = FontWeight.SemiBold)
        Text(
            tones.zip(fingering.fingers).joinToString("  ·  ") { (tone, finger) ->
                "${NoteNames.format(tone.name, notation)}: $finger (${FINGER_NAMES[finger]})"
            }
        )
        fingering.alternative?.let { alt ->
            Text(
                "También se usa: ${alt.joinToString("-")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Text(
            "1 = pulgar · 2 = índice · 3 = medio · 4 = anular · 5 = meñique. " +
                    "Es la digitación estándar de los métodos de piano para el acorde en posición cerrada; " +
                    "puede ajustarse según el tamaño de tu mano o la pieza que toques.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/** Teclado de 2 octavas (C3 a B4) con las notas del acorde y, opcionalmente, los dedos. */
@Composable
fun PianoKeyboard(notes: List<Int>, modifier: Modifier = Modifier, fingers: List<Int>? = null) {
    val bass = notes.firstOrNull()
    val outline = MaterialTheme.colorScheme.outline
    val fingerPaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
            isFakeBoldText = true
            color = android.graphics.Color.WHITE
        }
    }

    Canvas(modifier = modifier) {
        val octaves = 2
        val whiteCount = 7 * octaves
        val whiteW = size.width / whiteCount
        val blackW = whiteW * 0.6f
        val blackH = size.height * 0.62f
        val stroke = Stroke(width = 1.dp.toPx())

        for (i in 0 until whiteCount) {
            val midi = ChordVoicings.PIANO_START + (i / 7) * 12 + WHITE_PCS[i % 7]
            val fill = if (midi == bass) BassColor else if (midi in notes) ToneColor else Color.White
            val topLeft = Offset(i * whiteW, 0f)
            val keySize = Size(whiteW, size.height)
            drawRect(color = fill, topLeft = topLeft, size = keySize)
            drawRect(color = outline, topLeft = topLeft, size = keySize, style = stroke)
        }

        for (octave in 0 until octaves) {
            for ((pc, whiteIndex) in BLACK_KEYS) {
                val midi = ChordVoicings.PIANO_START + octave * 12 + pc
                val fill = if (midi == bass) BassColor else if (midi in notes) ToneColor else Color(0xFF212121)
                val x = (octave * 7 + whiteIndex + 1) * whiteW - blackW / 2f
                drawRect(color = fill, topLeft = Offset(x, 0f), size = Size(blackW, blackH))
                drawRect(color = outline, topLeft = Offset(x, 0f), size = Size(blackW, blackH), style = stroke)
            }
        }

        // Número de dedo sobre cada tecla del acorde
        if (fingers != null) {
            fingerPaint.textSize = min(whiteW * 0.7f, 16.dp.toPx())
            notes.zip(fingers).forEach { (midi, finger) ->
                val offset = midi - ChordVoicings.PIANO_START
                if (offset !in 0 until octaves * 12) return@forEach
                val octave = offset / 12
                val pc = offset % 12
                val whitePos = WHITE_PCS.indexOf(pc)
                val (x, y) = if (whitePos >= 0) {
                    (octave * 7 + whitePos + 0.5f) * whiteW to size.height - 8.dp.toPx()
                } else {
                    val whiteIndex = BLACK_KEYS.first { it.first == pc }.second
                    (octave * 7 + whiteIndex + 1) * whiteW to blackH - 6.dp.toPx()
                }
                drawContext.canvas.nativeCanvas.drawText(finger.toString(), x, y, fingerPaint)
            }
        }
    }
}

/** Diagrama de acorde: cuerdas verticales (6ª a la izquierda) y 5 trastes. */
@Composable
fun GuitarChordDiagram(voicing: GuitarVoicing, noteNames: List<String>, modifier: Modifier = Modifier) {
    val frets = voicing.frets
    val fretted = frets.filter { it > 0 }
    val maxFret = fretted.maxOrNull() ?: 0
    val baseFret = if (maxFret <= 5) 1 else fretted.min()
    val bassString = frets.indexOfFirst { it >= 0 }
    val lineColor = MaterialTheme.colorScheme.onSurface

    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(modifier = Modifier.fillMaxWidth()) {
            frets.forEachIndexed { s, f ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        text = when {
                            f < 0 -> "✕"
                            f == 0 -> "○"
                            else -> ""
                        },
                        color = if (f == 0 && s == bassString) BassColor else lineColor
                    )
                }
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp)
        ) {
            val rows = 5
            val colW = size.width / 6f
            val fretH = size.height / rows

            for (s in 0 until 6) {
                val x = (s + 0.5f) * colW
                drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1.5.dp.toPx())
            }
            for (r in 0..rows) {
                val y = r * fretH
                val width = if (r == 0 && baseFret == 1) 6.dp.toPx() else 1.5.dp.toPx()
                drawLine(lineColor, Offset(colW * 0.5f, y), Offset(size.width - colW * 0.5f, y), strokeWidth = width)
            }
            frets.forEachIndexed { s, f ->
                if (f > 0) {
                    val row = f - baseFret
                    drawCircle(
                        color = if (s == bassString) BassColor else ToneColor,
                        radius = min(colW, fretH) * 0.32f,
                        center = Offset((s + 0.5f) * colW, (row + 0.5f) * fretH)
                    )
                }
            }
        }

        Row(modifier = Modifier.fillMaxWidth()) {
            noteNames.forEach { name ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(name, fontSize = 12.sp)
                }
            }
        }

        if (baseFret > 1) {
            Text("Traste inicial: $baseFret", style = MaterialTheme.typography.bodySmall)
        }
    }
}