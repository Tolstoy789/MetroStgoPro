package com.metrostgo.app.presentation.route

import android.Manifest
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.metrostgo.app.domain.model.BestCarSource
import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.TransferReason
import com.metrostgo.app.presentation.components.ExpressTypeTag
import com.metrostgo.app.presentation.components.LineBadge
import com.metrostgo.app.presentation.components.LineBadges
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.ProvisionalNotice
import com.metrostgo.app.presentation.components.StationPickerDialog
import com.metrostgo.app.presentation.components.formatClp
import com.metrostgo.app.presentation.components.formatMinutes
import com.metrostgo.app.presentation.map.MapRouteHighlight
import com.metrostgo.app.presentation.map.MetroMap

private enum class PickerTarget { ORIGIN, DESTINATION }

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun RouteScreen(
    onOpenStation: (String) -> Unit,
    viewModel: RouteViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf<PickerTarget?>(null) }

    // POST_NOTIFICATIONS solo existe desde Android 13.
    val notificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS) { granted -> if (granted) viewModel.startAlert() }
    } else {
        null
    }

    MetroScaffold(title = "Planificar ruta") { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                StationSelectors(
                    origin = state.origin,
                    destination = state.destination,
                    onPickOrigin = { picker = PickerTarget.ORIGIN },
                    onPickDestination = { picker = PickerTarget.DESTINATION },
                    onSwap = viewModel::swap,
                )
            }
            item { ExpressModeSelector(state.expressMode, viewModel::setExpressMode) }
            if (state.isCalculating) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            state.message?.let { message -> item { Text(message, color = MaterialTheme.colorScheme.error) } }

            val route = state.route
            if (route != null) {
                item { RouteSummary(route, state) }
                item {
                    MetroMap(
                        lines = state.lines,
                        stations = state.stations,
                        highlight = MapRouteHighlight.from(route),
                        showFutureLines = false,
                        showGrid = false,
                        showZoomControls = false,
                        onStationClick = { onOpenStation(it.id) },
                        modifier = Modifier.fillMaxWidth().height(280.dp).clip(RoundedCornerShape(16.dp)),
                    )
                }
                items(route.segments) { segment ->
                    when (segment) {
                        is RouteSegment.Ride -> RideCard(segment, state, onSaveBestCar = { viewModel.saveBestCar(segment, it) })
                        is RouteSegment.Transfer -> TransferRow(segment, state)
                    }
                }
                item {
                    AlertButton(
                        active = state.alertActive,
                        stopsBefore = state.preferences.alertStopsBefore,
                        onStart = {
                            if (notificationPermission == null || notificationPermission.status.isGranted) {
                                viewModel.startAlert()
                            } else {
                                notificationPermission.launchPermissionRequest()
                            }
                        },
                        onStop = viewModel::stopAlert,
                    )
                }
                item {
                    ProvisionalNotice(
                        "Tiempos estimados según la distancia entre estaciones. Mejor vagón: estimado hasta que guardes tu propio dato.",
                    )
                }
            } else if (state.recentRoutes.isNotEmpty() && !state.isCalculating) {
                item { Text("Búsquedas recientes", style = MaterialTheme.typography.titleMedium) }
                items(state.recentRoutes) { recent ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { viewModel.useRecent(recent) }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.History, contentDescription = null)
                        Text("${state.name(recent.originId)} → ${state.name(recent.destinationId)}", Modifier.padding(start = 12.dp))
                    }
                }
            }
        }
    }

    picker?.let { target ->
        StationPickerDialog(
            title = if (target == PickerTarget.ORIGIN) "Origen" else "Destino",
            stations = state.stations,
            linesById = state.linesById,
            favoriteIds = state.favoriteIds,
            onDismiss = { picker = null },
            onPick = { station ->
                picker = null
                if (target == PickerTarget.ORIGIN) viewModel.setOrigin(station.id) else viewModel.setDestination(station.id)
            },
        )
    }
}

@Composable
private fun StationSelectors(
    origin: Station?,
    destination: Station?,
    onPickOrigin: () -> Unit,
    onPickDestination: () -> Unit,
    onSwap: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            StationField("Desde", origin?.name, onPickOrigin)
            StationField("Hasta", destination?.name, onPickDestination)
        }
        IconButton(onClick = onSwap) { Icon(Icons.Filled.SwapVert, contentDescription = "Invertir origen y destino") }
    }
}

@Composable
private fun StationField(label: String, value: String?, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value ?: "Elige una estación", style = MaterialTheme.typography.titleMedium)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExpressModeSelector(mode: ExpressMode, onChange: (ExpressMode) -> Unit) {
    Column {
        Text("Ruta Expresa", style = MaterialTheme.typography.labelLarge)
        val options = listOf(ExpressMode.AUTO to "Auto", ExpressMode.ALWAYS to "Activa", ExpressMode.NEVER to "Apagada")
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            options.forEachIndexed { index, (value, label) ->
                SegmentedButton(
                    selected = mode == value,
                    onClick = { onChange(value) },
                    shape = SegmentedButtonDefaults.itemShape(index, options.size),
                ) { Text(label) }
            }
        }
    }
}

@Composable
private fun RouteSummary(route: RouteResult, state: RouteUiState) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                "≈ ${formatMinutes(route.totalMinutes)}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
            val changes = route.lineChanges
            val express = route.expressTrainChanges.size
            Text(
                buildString {
                    append("${route.totalStops} paradas · ")
                    append(if (changes == 0) "sin combinaciones" else "$changes combinación" + if (changes > 1) "es" else "")
                    if (express > 0) append(" · $express cambio de tren expreso")
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LineBadges(route.linesUsed, state.linesById)
                if (route.expressActive) AssistChip(onClick = {}, label = { Text("Ruta Expresa activa") })
            }
            state.fare?.let { fare ->
                val amount = fare.amountClp
                if (amount != null) {
                    Text("Tarifa ${fare.profile.label}: ${formatClp(amount)} (${fare.block?.label?.lowercase().orEmpty()})")
                } else {
                    Text("El Metro está cerrado a esta hora.")
                }
            }
        }
    }
}

@Composable
private fun RideCard(ride: RouteSegment.Ride, state: RouteUiState, onSaveBestCar: (CarPosition) -> Unit) {
    val line = state.linesById[ride.line] ?: return
    var showSkipped by remember { mutableStateOf(false) }
    var carMenu by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineBadge(ride.line, line.colorArgb, size = 32)
                Column(Modifier.weight(1f)) {
                    Text("${state.name(ride.fromStationId)} → ${state.name(ride.toStationId)}", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Dirección ${state.name(ride.directionTerminalId)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(formatMinutes(ride.durationMinutes), style = MaterialTheme.typography.titleMedium)
            }
            ride.trainRoute?.let { route ->
                val text = when (route) {
                    ExpressType.COMUN -> "Sirve cualquier tren (Rojo o Verde)"
                    ExpressType.ROJA -> "Toma un tren de Ruta Roja"
                    ExpressType.VERDE -> "Toma un tren de Ruta Verde"
                }
                ExpressTypeTag(route, text = text)
            }
            val stops = ride.stationIds.size - 1
            Text(
                if (ride.trainRoute == ExpressType.ROJA || ride.trainRoute == ExpressType.VERDE) {
                    "${ride.stopIds.size - 1} paradas · pasa sin detenerse por ${ride.skippedStationIds.size}"
                } else {
                    "$stops ${if (stops == 1) "estación" else "estaciones"}"
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (ride.skippedStationIds.isNotEmpty() && ride.trainRoute != ExpressType.COMUN) {
                TextButton(onClick = { showSkipped = !showSkipped }) {
                    Text(if (showSkipped) "Ocultar estaciones" else "Ver detenciones")
                }
                if (showSkipped) {
                    ride.stationIds.forEach { id ->
                        val stopsHere = id in ride.stopIds
                        Text(
                            (if (stopsHere) "● " else "○ ") + state.name(id) + if (stopsHere) "" else " (no se detiene)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (stopsHere) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            ride.recommendedCar?.let { car ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Train, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(
                        "Mejor vagón: ${car.label}",
                        modifier = Modifier.padding(start = 6.dp).weight(1f),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    TextButton(onClick = { carMenu = true }) {
                        Text(if (ride.recommendedCarSource == BestCarSource.USER) "Tu dato" else "Estimado · editar")
                    }
                    DropdownMenu(expanded = carMenu, onDismissRequest = { carMenu = false }) {
                        CarPosition.entries.forEach { position ->
                            DropdownMenuItem(
                                text = { Text(position.label) },
                                onClick = {
                                    carMenu = false
                                    onSaveBestCar(position)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferRow(transfer: RouteSegment.Transfer, state: RouteUiState) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (transfer.reason) {
            TransferReason.LINE_CHANGE -> {
                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null)
                Text(
                    "Combina a ${transfer.toLine.code} en ${state.name(transfer.stationId)} (+${formatMinutes(transfer.durationMinutes)})",
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            TransferReason.EXPRESS_TRAIN_CHANGE -> {
                Icon(Icons.Filled.SyncAlt, contentDescription = null)
                Column(Modifier.padding(start = 8.dp)) {
                    Text(
                        "Cambia de tren en ${state.name(transfer.stationId)} (estación Común)",
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "Bájate del tren ${transfer.fromTrainRoute?.label ?: ""} y espera uno de ${transfer.toTrainRoute?.label ?: ""} en el mismo andén.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
    }
    Spacer(Modifier.height(2.dp))
}

@Composable
private fun AlertButton(active: Boolean, stopsBefore: Int, onStart: () -> Unit, onStop: () -> Unit) {
    if (active) {
        FilledTonalButton(onClick = onStop, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.NotificationsOff, contentDescription = null)
            Text("Detener alerta de bajada", Modifier.padding(start = 8.dp))
        }
    } else {
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth()) {
            Icon(Icons.Filled.NotificationsActive, contentDescription = null)
            val whenText = if (stopsBefore == 0) "al llegar" else "$stopsBefore parada${if (stopsBefore > 1) "s" else ""} antes"
            Text("Activar alerta de bajada ($whenText)", Modifier.padding(start = 8.dp))
        }
    }
}
