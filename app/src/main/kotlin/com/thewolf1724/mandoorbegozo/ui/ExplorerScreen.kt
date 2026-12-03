// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.thewolf1724.mandoorbegozo.MainViewModel
import com.thewolf1724.mandoorbegozo.explorer.Candidate
import com.thewolf1724.mandoorbegozo.explorer.ScanMode
import com.thewolf1724.mandoorbegozo.explorer.SearchPlan
import java.util.Locale

private val INTERVALS = listOf(700L, 1_200L, 2_500L)

@Composable
fun ExplorerScreen(model: MainViewModel) {
    val settings = model.explorer
    val plan = model.plan
    val protocol = settings.mode.protocol
    var found by remember { mutableStateOf<List<Candidate>?>(null) }

    // La pantalla no se apaga mientras se barre.
    val view = LocalView.current
    DisposableEffect(model.scanning) {
        view.keepScreenOn = model.scanning
        onDispose { view.keepScreenOn = false }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "Enchufa el calefactor, apunta con el móvil a su receptor y pulsa Iniciar. " +
                "Cuando reaccione (pitido, luz o pantalla), pulsa \"Este funciona\". No lo dejes sin vigilancia: se pausa cada 5 minutos y al terminar " +
                "conviene comprobar que el calefactor queda apagado.",
            style = MaterialTheme.typography.bodyMedium,
        )

        Chips(ScanMode.entries, { it == settings.mode }, { it.label }) { model.configure(settings.copy(mode = it)) }

        Text("Portadora", style = MaterialTheme.typography.labelLarge)
        Chips(SearchPlan.FREQUENCIES, { it in settings.frequencies }, { "${it / 1000} kHz" }) { f ->
            val next = SearchPlan.FREQUENCIES.filter { (it in settings.frequencies) != (it == f) }
            if (next.isNotEmpty()) model.configure(settings.copy(frequencies = next))
        }

        if (protocol != null && protocol.addressBits > 0) {
            OutlinedTextField(
                value = settings.addressText(),
                onValueChange = { model.configure(settings.copy(addresses = settings.addresses + (settings.mode to it))) },
                label = { Text("Direcciones en hex (ej. 00, 80, 10-1F)") },
                isError = plan == null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Text("Pausa entre códigos", style = MaterialTheme.typography.labelLarge)
        Chips(INTERVALS, { it == settings.intervalMs }, { String.format(Locale.getDefault(), "%.1f s", it / 1000f) }) {
            model.configure(settings.copy(intervalMs = it))
        }

        if (plan == null) {
            Text("Revisa las direcciones: no se entienden o no caben en ${settings.mode.label}.", color = MaterialTheme.colorScheme.error)
        } else {
            val position = model.position()
            val current = plan[position]
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val minutes = (plan.size - position) * settings.intervalMs / 60_000
                    Text("${position + 1} de ${plan.size} · quedan unos $minutes min", style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { (position + 1f) / plan.size }, modifier = Modifier.fillMaxWidth())
                    Text(current.code.describe(), style = MaterialTheme.typography.titleMedium)
                    if (settings.mode == ScanMode.KNOWN) Text(current.label, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Button(
            onClick = { if (model.scanning) model.pause() else model.start() },
            enabled = plan != null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (model.scanning) "Pausar" else "Iniciar") }

        Button(
            onClick = { model.pause(); found = model.recent },
            enabled = model.recent.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().heightIn(min = 72.dp),
        ) { Text("Este funciona", style = MaterialTheme.typography.titleLarge) }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { model.step(-1) }, enabled = plan != null) { Text("Anterior") }
            OutlinedButton(onClick = { model.step(1) }, enabled = plan != null) { Text("Siguiente") }
            TextButton(onClick = model::restart, enabled = plan != null) { Text("Reiniciar") }
        }
    }

    found?.let { FoundDialog(model, it) { found = null } }
}

/**
 * Entre que el aparato reacciona y se pulsa el botón pasan uno o dos códigos, así que se ofrecen
 * los últimos emitidos para reenviarlos, afinar la portadora y guardar el bueno.
 */
@Composable
private fun FoundDialog(model: MainViewModel, recent: List<Candidate>, close: () -> Unit) {
    var chosen by remember { mutableStateOf(recent.first()) }
    var frequency by remember { mutableStateOf(chosen.code.frequency) }
    var target by remember { mutableStateOf(model.buttons.firstOrNull()?.id) }
    var newName by remember { mutableStateOf("") }
    val code = chosen.code.copy(frequency = frequency)

    AlertDialog(
        onDismissRequest = close,
        title = { Text("¿Cuál ha funcionado?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("1. Toca cada uno para reenviarlo y quédate con el que reacciona. El primero es el último enviado.")
                for (candidate in recent) {
                    val select = {
                        chosen = candidate
                        frequency = candidate.code.frequency
                        model.test(candidate.code)
                    }
                    Row(Modifier.fillMaxWidth().clickable(onClick = select), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = candidate == chosen, onClick = select)
                        Column {
                            Text(candidate.code.describe(), style = MaterialTheme.typography.bodyMedium)
                            Text(candidate.label, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text("2. Portadora (al tocarla se reenvía; deja la que mejor responda desde lejos).")
                Chips(SearchPlan.FREQUENCIES, { it == frequency }, { "${it / 1000} kHz" }) {
                    frequency = it
                    model.test(chosen.code.copy(frequency = it))
                }
                Text("3. Guardar en el botón:")
                Chips(model.buttons.map { it.id } + "", { it == (target ?: "") }, { id ->
                    model.buttons.firstOrNull { it.id == id }?.name ?: "Nuevo"
                }) { target = it.ifEmpty { null } }
                if (target == null) {
                    OutlinedTextField(newName, { newName = it }, label = { Text("Nombre del botón nuevo") }, singleLine = true)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = target != null || newName.isNotBlank(),
                onClick = {
                    model.assign(code, target, newName)
                    close()
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancelar") } },
    )
}
