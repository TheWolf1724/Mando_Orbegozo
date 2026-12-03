// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Tab
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thewolf1724.mandoorbegozo.MainViewModel
import com.thewolf1724.mandoorbegozo.update.UpdateState
import com.thewolf1724.mandoorbegozo.update.Updater
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

private val Claro = lightColorScheme(primary = Color(0xFFA84712), onPrimary = Color.White, secondaryContainer = Color(0xFFFFDBC9))
private val Oscuro = darkColorScheme(primary = Color(0xFFFFB68F), onPrimary = Color(0xFF552000), secondaryContainer = Color(0xFF773200))

@Composable
fun App(model: MainViewModel) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Oscuro else Claro) {
        var tab by rememberSaveable { mutableIntStateOf(0) }
        val snackbar = remember { SnackbarHostState() }
        val update by Updater.state.collectAsStateWithLifecycle()

        // El efecto no depende del mensaje: si se reiniciara al vaciarlo, cancelaría el aviso.
        LaunchedEffect(Unit) {
            snapshotFlow { model.message }.filterNotNull().collectLatest {
                model.message = null
                snackbar.showSnackbar(it)
            }
        }

        Scaffold(
            topBar = {
                PrimaryTabRow(selectedTabIndex = tab, modifier = Modifier.statusBarsPadding()) {
                    listOf("Mando", "Explorador", "Ajustes").forEachIndexed { i, title ->
                        Tab(selected = tab == i, onClick = { model.pause(); model.stopRepeat(); tab = i }, text = { Text(title) })
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Column(Modifier.padding(padding)) {
                // El mensaje de "buscando" y "al día" solo interesa en Ajustes.
                if (tab == 2 || update !is UpdateState.Checking && update !is UpdateState.UpToDate) {
                    UpdateBanner(model, update)
                }
                when (tab) {
                    0 -> RemoteScreen(model)
                    1 -> ExplorerScreen(model)
                    else -> SettingsScreen(model)
                }
            }
        }
    }
}

@Composable
private fun UpdateBanner(model: MainViewModel, state: UpdateState) {
    if (state is UpdateState.Idle) return
    Card(Modifier.fillMaxWidth().padding(12.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (state) {
                is UpdateState.Available -> {
                    Text("Versión ${state.release.version} disponible", style = MaterialTheme.typography.titleMedium)
                    if (state.release.notes.isNotEmpty()) Text(state.release.notes, style = MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { model.installUpdate(state.release) }) { Text("Actualizar") }
                        TextButton(onClick = Updater::dismiss) { Text("Más tarde") }
                    }
                }
                is UpdateState.Downloading -> {
                    Text("Descargando la actualización")
                    LinearProgressIndicator(progress = { state.progress }, modifier = Modifier.fillMaxWidth())
                }
                UpdateState.Installing -> Text("Instalando la actualización")
                is UpdateState.NeedsConfirmation -> {
                    Text("Android necesita que confirmes la instalación")
                    val context = LocalContext.current
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { Updater.confirm(context, state.intent) }) { Text("Instalar") }
                        TextButton(onClick = Updater::dismiss) { Text("Más tarde") }
                    }
                }
                UpdateState.Checking -> Text("Buscando actualizaciones")
                UpdateState.UpToDate -> {
                    Text("Tienes la última versión")
                    TextButton(onClick = Updater::dismiss) { Text("Cerrar") }
                }
                is UpdateState.Failed -> {
                    Text(state.message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = Updater::dismiss) { Text("Cerrar") }
                }
                UpdateState.Idle -> Unit
            }
        }
    }
}

/** Fila de opciones que salta de línea; se usa en el explorador y en el editor. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Chips(options: List<T>, selected: (T) -> Boolean, label: (T) -> String, onClick: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (option in options) {
            FilterChip(selected = selected(option), onClick = { onClick(option) }, label = { Text(label(option)) })
        }
    }
}
