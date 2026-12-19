package com.metrostgo.app.presentation.fare

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.SectionCard
import com.metrostgo.app.presentation.components.formatClp
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun FareScreen(viewModel: FareViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showTimePicker by remember { mutableStateOf(false) }

    MetroScaffold(title = "Calculadora de tarifas") { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            state.quote?.let { quote ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                ) {
                    Column(Modifier.fillMaxWidth().padding(20.dp)) {
                        Text(quote.profile.label, style = MaterialTheme.typography.titleMedium)
                        Text(
                            quote.amountClp?.let(::formatClp) ?: "Cerrado",
                            style = MaterialTheme.typography.displayMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            (quote.block?.label ?: "Fuera del horario de servicio") +
                                " · " + quote.at.toLocalTime().format(timeFormat),
                        )
                        quote.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }

            SectionCard("Perfil") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FareProfile.entries.forEach { profile ->
                        FilterChip(
                            selected = state.profile == profile,
                            onClick = { viewModel.setProfile(profile) },
                            label = { Text(profile.label) },
                        )
                    }
                }
                Text(state.profile.detail, style = MaterialTheme.typography.bodySmall)
            }

            SectionCard("Cuándo viajas") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = state.usesNow, onClick = viewModel::useNow, label = { Text("Ahora") })
                    DayType.entries.forEach { day ->
                        FilterChip(
                            selected = state.dayType == day,
                            onClick = { viewModel.setDayType(day) },
                            label = { Text(day.label) },
                        )
                    }
                }
                OutlinedButton(onClick = { showTimePicker = true }) {
                    Text("Hora: " + (state.time?.format(timeFormat) ?: "ahora"))
                }
            }

            SectionCard("Tramos de lunes a viernes") {
                fun amount(block: FareBlock) = state.adultFares[block]?.let(::formatClp) ?: "—"
                FareRow("Punta", "07:00–08:59 y 18:00–19:59", amount(FareBlock.PUNTA))
                FareRow("Valle", "09:00–17:59 y 20:00–20:44", amount(FareBlock.VALLE))
                FareRow("Bajo", "06:00–06:59 y 20:45–23:00", amount(FareBlock.BAJO))
                Text(
                    "Sábado (06:30–23:00), domingo y feriados (07:30–23:00): tarifa valle.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            if (state.allProfiles.isNotEmpty()) {
                SectionCard("Todos los perfiles a esta hora") {
                    state.allProfiles.forEach { q ->
                        FareRow(q.profile.label, q.profile.detail, q.amountClp?.let(::formatClp) ?: "—")
                    }
                }
            }
            Text(
                "Fuente: metro.cl, tarifas vigentes desde febrero de 2026 (consultado el 12-dic-2026). " +
                    "Si Metro cambia los montos, llegan con los datos de la red (Ajustes).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showTimePicker) {
        val initial = state.time ?: LocalTime.now()
        val pickerState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Hora del viaje") },
            text = { TimePicker(state = pickerState) },
            confirmButton = {
                TextButton(onClick = {
                    showTimePicker = false
                    viewModel.setTime(LocalTime.of(pickerState.hour, pickerState.minute))
                }) { Text("Aceptar") }
            },
            dismissButton = { TextButton(onClick = { showTimePicker = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun FareRow(title: String, subtitle: String, amount: String) {
    Row(Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(amount, style = MaterialTheme.typography.titleMedium)
    }
}
