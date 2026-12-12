package com.metrostgo.app.presentation.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.SectionCard
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()

    MetroScaffold(
        title = "Ajustes",
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard("Tema") {
                ThemeMode.entries.forEach { mode ->
                    RadioRow(mode.label, prefs.themeMode == mode) { viewModel.setTheme(mode) }
                }
            }

            SectionCard("Ruta Expresa") {
                ExpressMode.entries.forEach { mode ->
                    RadioRow(mode.label, prefs.expressMode == mode) { viewModel.setExpressMode(mode) }
                }
                Text(
                    "La app no conoce los festivos: en un festivo hábil, usa \"Desactivada\" o cambia el modo en la pantalla de ruta.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Penalización por combinación") {
                val minutes = prefs.transferPenaltyMinutes.roundToInt()
                Text("$minutes min por cada cambio de línea")
                Slider(
                    value = prefs.transferPenaltyMinutes.toFloat(),
                    onValueChange = { viewModel.setTransferPenalty(it.roundToInt().toDouble()) },
                    valueRange = 0f..15f,
                    steps = 14,
                )
                Text(
                    "Súbela si prefieres rutas con menos combinaciones aunque tarden un poco más.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Alerta de bajada") {
                val stops = prefs.alertStopsBefore
                Text(if (stops == 0) "Avisar al llegar al destino" else "Avisar $stops parada${if (stops > 1) "s" else ""} antes")
                Slider(
                    value = stops.toFloat(),
                    onValueChange = { viewModel.setAlertStopsBefore(it.roundToInt()) },
                    valueRange = 0f..3f,
                    steps = 2,
                )
                SwitchRow("Vibrar", prefs.alertVibrate, viewModel::setAlertVibrate)
            }

            SectionCard("Mapa") {
                SwitchRow("Mostrar líneas futuras (L7, L8, L9)", prefs.showFutureLines, viewModel::setShowFutureLines)
            }

            SectionCard("Datos") {
                OutlinedButton(onClick = viewModel::clearRecent) { Text("Borrar búsquedas recientes") }
                Text(
                    "Red y coordenadas: Wikidata (12-dic-2026). Ruta Expresa: Metro (L5 con el cambio del 14-dic-2026). " +
                        "Tarifas y horarios: metro.cl. Servicios por estación, primer/último tren por estación y mejor vagón: provisorios.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
