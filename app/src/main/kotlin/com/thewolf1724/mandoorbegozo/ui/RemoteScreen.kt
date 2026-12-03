// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.thewolf1724.mandoorbegozo.MainViewModel
import com.thewolf1724.mandoorbegozo.data.RemoteButton
import com.thewolf1724.mandoorbegozo.explorer.SearchPlan
import com.thewolf1724.mandoorbegozo.ir.IrCode
import com.thewolf1724.mandoorbegozo.ir.Protocol

@Composable
fun RemoteScreen(model: MainViewModel) {
    var editing by remember { mutableStateOf(false) }
    var target by remember { mutableStateOf<RemoteButton?>(null) }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        model.repeating?.let { name ->
            item(span = { GridItemSpan(maxLineSpan) }) {
                OutlinedButton(onClick = model::stopRepeat, modifier = Modifier.fillMaxWidth()) { Text("Detener \"$name\"") }
            }
        }
        if (editing) {
            item(span = { GridItemSpan(maxLineSpan) }) { Text("Pulsa un botón para editarlo.") }
        }
        items(model.buttons, key = { it.id }) { button ->
            FilledTonalButton(
                onClick = { if (editing) target = button else model.press(button) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(button.name, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                    if (model.codeOf(button) == null) Text("sin código", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { editing = !editing }) { Text(if (editing) "Terminar edición" else "Editar") }
                if (editing) OutlinedButton(onClick = { target = model.newButton() }) { Text("Añadir botón") }
            }
        }
    }

    target?.let { ButtonEditor(model, it) { target = null } }
}

private enum class Source(val label: String) { CODE("Código"), RAW("Captura"), REPEAT("Repetir"), NONE("Ninguno") }

@Composable
private fun ButtonEditor(model: MainViewModel, button: RemoteButton, close: () -> Unit) {
    val code = button.code
    val exists = model.buttons.any { it.id == button.id }
    var name by remember { mutableStateOf(button.name) }
    var source by remember {
        mutableStateOf(
            when {
                code?.protocol == Protocol.RAW -> Source.RAW
                code != null -> Source.CODE
                button.repeatOf != null -> Source.REPEAT
                exists -> Source.NONE
                else -> Source.CODE
            },
        )
    }
    var protocol by remember { mutableStateOf(code?.protocol?.takeIf { it != Protocol.RAW } ?: Protocol.NEC) }
    var frequency by remember { mutableStateOf(code?.frequency ?: 38_000) }
    var address by remember { mutableStateOf(code?.let { IrCode.hex(it.address, it.protocol.addressBits.coerceAtLeast(4)) } ?: "00") }
    var command by remember { mutableStateOf(code?.let { IrCode.hex(it.command, it.protocol.commandBits.coerceAtLeast(4)) } ?: "") }
    var raw by remember { mutableStateOf(code?.raw?.joinToString(",").orEmpty()) }
    var repeatOf by remember { mutableStateOf(button.repeatOf) }
    var times by remember { mutableStateOf(button.times.toString()) }

    fun builtCode(): IrCode? = when (source) {
        Source.CODE -> {
            val a = if (protocol.addressBits == 0) 0 else address.trim().toIntOrNull(16)
            val c = command.trim().toIntOrNull(16)
            if (a == null || c == null) null else IrCode(protocol, frequency, a, c).takeIf { it.isValid() }
        }
        // Manda la portadora elegida: el sketch siempre escribe 38000 en su cabecera.
        Source.RAW -> IrCode.parseRaw(raw, frequency)?.copy(frequency = frequency)
        else -> null
    }

    val count = times.toIntOrNull()
    val valid = name.isNotBlank() && when (source) {
        Source.CODE, Source.RAW -> builtCode() != null
        Source.REPEAT -> repeatOf != null && count != null && count in 1..RemoteButton.MAX_TIMES
        Source.NONE -> true
    }

    AlertDialog(
        onDismissRequest = close,
        title = { Text(if (exists) "Editar botón" else "Botón nuevo") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Nombre") }, singleLine = true)
                Chips(Source.entries, { it == source }, { it.label }) { source = it }
                when (source) {
                    Source.CODE -> {
                        Chips(Protocol.entries.filter { it != Protocol.RAW }, { it == protocol }, { it.label }) { protocol = it }
                        if (protocol.addressBits > 0) {
                            OutlinedTextField(address, { address = it }, label = { Text("Dirección (hex)") }, singleLine = true)
                        }
                        OutlinedTextField(command, { command = it }, label = { Text("Orden (hex)") }, singleLine = true)
                    }
                    Source.RAW -> OutlinedTextField(
                        raw,
                        { raw = it },
                        label = { Text("Pega la línea RAW del Arduino") },
                        minLines = 3,
                        maxLines = 6,
                    )
                    Source.REPEAT -> {
                        Text("Repite el código de:")
                        val options = model.buttons.filter { it.id != button.id && it.code != null || it.id == repeatOf }
                        if (options.isEmpty()) Text("Ningún otro botón tiene código todavía.")
                        Chips(options, { it.id == repeatOf }, { it.name }) { repeatOf = it.id }
                        OutlinedTextField(
                            times,
                            { times = it },
                            label = { Text("Veces (1 a ${RemoteButton.MAX_TIMES})") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                        )
                    }
                    Source.NONE -> Text("El botón queda sin código.")
                }
                if (source == Source.CODE || source == Source.RAW) {
                    Chips(SearchPlan.FREQUENCIES, { it == frequency }, { "${it / 1000} kHz" }) { frequency = it }
                    OutlinedButton(onClick = { builtCode()?.let(model::test) }, enabled = builtCode() != null) { Text("Probar") }
                }
                if (exists) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { model.move(button.id, -1) }) { Text("Antes") }
                        TextButton(onClick = { model.move(button.id, 1) }) { Text("Después") }
                        TextButton(onClick = { model.delete(button.id); close() }) {
                            Text("Eliminar", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = valid,
                onClick = {
                    val repeat = source == Source.REPEAT
                    model.save(
                        RemoteButton(
                            id = button.id,
                            name = name.trim(),
                            code = builtCode(),
                            repeatOf = repeatOf.takeIf { repeat },
                            times = if (repeat) count ?: 1 else 1,
                        ),
                    )
                    close()
                },
            ) { Text("Guardar") }
        },
        dismissButton = { TextButton(onClick = close) { Text("Cancelar") } },
    )
}
