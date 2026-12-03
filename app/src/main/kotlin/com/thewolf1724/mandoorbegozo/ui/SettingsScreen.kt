// Mando Orbegozo — Autor: TheWolf1724
package com.thewolf1724.mandoorbegozo.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thewolf1724.mandoorbegozo.BANNER
import com.thewolf1724.mandoorbegozo.BuildConfig
import com.thewolf1724.mandoorbegozo.MainViewModel

@Composable
fun SettingsScreen(model: MainViewModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Versión ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Buscar actualizaciones al abrir (una vez al día)", Modifier.weight(1f))
            Switch(checked = model.autoUpdate, onCheckedChange = model::setAutoUpdates)
        }
        Button(onClick = { model.checkUpdates(manual = true) }) { Text("Buscar actualizaciones ahora") }

        HorizontalDivider()

        Text("Emisor infrarrojo", style = MaterialTheme.typography.titleMedium)
        if (model.sender.available) {
            Text("Disponible. Portadoras admitidas: ${model.sender.frequencyRanges().ifEmpty { "no declaradas" }}")
        } else {
            Text("Este móvil no tiene emisor infrarrojo.", color = MaterialTheme.colorScheme.error)
        }

        HorizontalDivider()

        Text(BANNER, fontFamily = FontFamily.Monospace, fontSize = 8.sp, lineHeight = 10.sp, softWrap = false)
        Text(
            "Códigos de partida: Flipper-IRDB (CC0 1.0). Las actualizaciones se descargan de GitHub " +
                "y no se envía ningún dato.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
