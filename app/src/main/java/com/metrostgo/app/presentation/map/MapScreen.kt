package com.metrostgo.app.presentation.map

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.presentation.components.ExpressTypeTag
import com.metrostgo.app.presentation.components.LineBadge
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.StationPickerDialog

/** Cómo se muestra la red en la pestaña Mapa. */
enum class MapViewMode(val label: String) {
    /** Mapa de la red completa (esquemático o geográfico). */
    NETWORK("Red"),

    /** Una franja por línea, como el diagrama de los trenes. */
    LINEAR("Lineal"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    onOpenStation: (String) -> Unit,
    onRouteFrom: (String) -> Unit,
    onRouteTo: (String) -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: MapViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showSearch by remember { mutableStateOf(false) }
    var viewMode by rememberSaveable { mutableStateOf(MapViewMode.NETWORK) }

    // La vista lineal se lee mejor de lado: gira la pantalla mientras está elegida y la
    // devuelve a como estaba al volver a Red o salir del mapa.
    val activity = LocalContext.current.findActivity()
    DisposableEffect(viewMode, activity) {
        activity?.requestedOrientation = if (viewMode == MapViewMode.LINEAR) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose {
            // Al girar, la actividad se recrea: no soltar la orientación o volvería a girar.
            if (activity != null && !activity.isChangingConfigurations) {
                activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    MetroScaffold(
        title = "MetroStgo Pro",
        actions = {
            IconButton(onClick = { showSearch = true }) {
                Icon(Icons.Filled.Search, contentDescription = "Buscar estación")
            }
            IconButton(onClick = viewModel::toggleFutureLines) {
                Icon(
                    if (state.showFutureLines) Icons.Filled.Layers else Icons.Filled.LayersClear,
                    contentDescription = if (state.showFutureLines) "Ocultar líneas futuras" else "Mostrar líneas futuras",
                )
            }
            IconButton(onClick = onOpenSettings) {
                Icon(Icons.Filled.Settings, contentDescription = "Ajustes")
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                MapViewMode.entries.forEachIndexed { index, mode ->
                    SegmentedButton(
                        selected = viewMode == mode,
                        onClick = { viewMode = mode },
                        shape = SegmentedButtonDefaults.itemShape(index = index, count = MapViewMode.entries.size),
                    ) { Text(mode.label) }
                }
            }
            Box(Modifier.fillMaxSize()) {
                if (state.isLoading) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center))
                } else when (viewMode) {
                    MapViewMode.NETWORK -> {
                        MetroMap(
                            lines = state.lines,
                            stations = state.stations,
                            selectedStationId = state.selectedStation?.id,
                            showFutureLines = state.showFutureLines,
                            schematic = state.schematicMap,
                            onStationClick = { viewModel.selectStation(it.id) },
                            modifier = Modifier.fillMaxSize(),
                        )
                        if (state.showFutureLines) {
                            Text(
                                text = "Futuras (trazado aproximado): guiones en construcción (L7, L9), puntos en proyecto (L8)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.align(Alignment.BottomStart).padding(start = 12.dp, end = 76.dp, bottom = 12.dp),
                            )
                        }
                    }
                    MapViewMode.LINEAR -> LinearLinesView(
                        lines = state.lines,
                        stations = state.stations,
                        intermodalIds = state.intermodalIds,
                        selectedStationId = state.selectedStation?.id,
                        showFutureLines = state.showFutureLines,
                        onStationClick = { viewModel.selectStation(it.id) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }

    if (showSearch) {
        StationPickerDialog(
            title = "Buscar estación",
            stations = state.stations,
            linesById = state.linesById,
            favoriteIds = state.favoriteIds,
            onDismiss = { showSearch = false },
            onPick = {
                showSearch = false
                viewModel.selectStation(it.id)
            },
        )
    }

    state.selectedStation?.let { station ->
        ModalBottomSheet(
            onDismissRequest = { viewModel.selectStation(null) },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        ) {
            StationSheet(
                station = station,
                state = state,
                onOpenStation = {
                    viewModel.selectStation(null)
                    onOpenStation(station.id)
                },
                onRouteFrom = {
                    viewModel.selectStation(null)
                    onRouteFrom(station.id)
                },
                onRouteTo = {
                    viewModel.selectStation(null)
                    onRouteTo(station.id)
                },
            )
        }
    }
}

@Composable
private fun StationSheet(
    station: Station,
    state: MapUiState,
    onOpenStation: () -> Unit,
    onRouteFrom: () -> Unit,
    onRouteTo: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(station.name, style = MaterialTheme.typography.headlineSmall)
        if (!station.isOperational) {
            val future = station.plannedLines.joinToString { it.code }
            Text(
                "Estación futura ($future). Ubicación aproximada.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        station.lines.sortedBy { it.ordinal }.forEach { lineId ->
            val line = state.linesById[lineId] ?: return@forEach
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineBadge(lineId, line.colorArgb)
                Text(line.displayName, modifier = Modifier.weight(1f))
                station.expressTypeOn(lineId)?.let { ExpressTypeTag(it) }
            }
        }
        if (station.plannedLines.isNotEmpty() && station.isOperational) {
            Text(
                "Futura combinación con ${station.plannedLines.joinToString { it.code }}",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (station.isOperational) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onRouteFrom, modifier = Modifier.weight(1f)) { Text("Desde aquí") }
                FilledTonalButton(onClick = onRouteTo, modifier = Modifier.weight(1f)) { Text("Hasta aquí") }
            }
            OutlinedButton(onClick = onOpenStation, modifier = Modifier.fillMaxWidth()) { Text("Ver ficha de la estación") }
        }
    }
}

/** Actividad que aloja un contexto de Compose (puede venir envuelto en ContextWrapper). */
private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
