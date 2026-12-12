package com.metrostgo.app.presentation.nearby

import android.Manifest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.google.accompanist.permissions.shouldShowRationale
import com.metrostgo.app.domain.model.NearbyStation
import com.metrostgo.app.presentation.components.LineBadges
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.formatDistance

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun NearbyScreen(
    onOpenStation: (String) -> Unit,
    onRouteFrom: (String) -> Unit,
    viewModel: NearbyViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    // Permisos granulares: el usuario puede conceder solo la ubicación aproximada.
    val permissions = rememberMultiplePermissionsState(
        listOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION),
    )
    val coarse = permissions.permissions.first { it.permission == Manifest.permission.ACCESS_COARSE_LOCATION }
    val fine = permissions.permissions.first { it.permission == Manifest.permission.ACCESS_FINE_LOCATION }
    val anyGranted = coarse.status.isGranted || fine.status.isGranted

    LaunchedEffect(anyGranted) { if (anyGranted) viewModel.startUpdates() }
    DisposableEffect(Unit) { onDispose { viewModel.stopUpdates() } }

    MetroScaffold(title = "Estaciones cercanas") { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!anyGranted) {
                item {
                    Card {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.LocationOn, contentDescription = null)
                            Text("Necesitamos tu ubicación", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (permissions.shouldShowRationale) {
                                    "Sin ubicación no podemos calcular qué estaciones tienes cerca. Puedes elegir ubicación aproximada si prefieres."
                                } else {
                                    "Se usa solo en el teléfono para calcular las 3 estaciones más cercanas. No se envía a ningún servidor."
                                },
                            )
                            Button(onClick = { permissions.launchMultiplePermissionRequest() }) { Text("Permitir ubicación") }
                        }
                    }
                }
                return@LazyColumn
            }
            if (!fine.status.isGranted) {
                item {
                    Card {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Usando ubicación aproximada (±1–3 km). La precisa mejora el resultado.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = { fine.launchPermissionRequest() }) { Text("Usar precisa") }
                        }
                    }
                }
            }
            state.error?.let { error ->
                item {
                    Column {
                        Text(error, color = MaterialTheme.colorScheme.error)
                        OutlinedButton(onClick = viewModel::startUpdates) { Text("Reintentar") }
                    }
                }
            }
            if (state.isLocating && state.nearby.isEmpty()) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator()
                        Text("Buscando tu ubicación…", Modifier.padding(start = 12.dp))
                    }
                }
            }
            itemsIndexed(state.nearby, key = { _, item -> item.station.id }) { index, item ->
                NearbyCard(index + 1, item, state, onOpenStation, onRouteFrom)
            }
            if (state.nearby.isNotEmpty()) {
                item {
                    Text(
                        "Distancia en línea recta; el tiempo a pie considera 4,8 km/h y el trazado de las calles.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun NearbyCard(
    rank: Int,
    item: NearbyStation,
    state: NearbyUiState,
    onOpenStation: (String) -> Unit,
    onRouteFrom: (String) -> Unit,
) {
    ElevatedCard(onClick = { onOpenStation(item.station.id) }, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("$rank.", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(item.station.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 8.dp))
                LineBadges(item.station.lines, state.linesById)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.DirectionsWalk, contentDescription = null)
                Text(
                    "${formatDistance(item.distanceMeters)} · ≈ ${item.walkingMinutes} min a pie",
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            OutlinedButton(onClick = { onRouteFrom(item.station.id) }) { Text("Ruta desde aquí") }
        }
    }
}
