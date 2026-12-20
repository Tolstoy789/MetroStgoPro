package com.metrostgo.app.presentation.station

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DirectionsBike
import androidx.compose.material.icons.filled.Accessible
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.LocalLibrary
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.StationDetail
import com.metrostgo.app.domain.model.StationService
import com.metrostgo.app.presentation.components.ExpressTypeTag
import com.metrostgo.app.presentation.components.LineBadge
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.ProvisionalNotice
import com.metrostgo.app.presentation.components.SectionCard
import java.time.format.DateTimeFormatter
import java.util.Locale

private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun StationDetailScreen(
    onBack: () -> Unit,
    onRouteFrom: (String) -> Unit,
    onRouteTo: (String) -> Unit,
    viewModel: StationDetailViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val ready = state as? StationDetailUiState.Ready

    MetroScaffold(
        title = ready?.detail?.station?.name ?: "Estación",
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
        },
        actions = {
            if (ready != null) {
                IconButton(onClick = viewModel::toggleFavorite) {
                    Icon(
                        if (ready.detail.isFavorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = if (ready.detail.isFavorite) "Quitar de favoritas" else "Agregar a favoritas",
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (val s = state) {
                StationDetailUiState.Loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                StationDetailUiState.NotFound -> Text("No encontramos esta estación.", Modifier.align(Alignment.Center))
                is StationDetailUiState.Ready -> StationDetailContent(
                    detail = s.detail,
                    onRouteFrom = { onRouteFrom(s.detail.station.id) },
                    onRouteTo = { onRouteTo(s.detail.station.id) },
                )
            }
        }
    }
}

@Composable
private fun StationDetailContent(detail: StationDetail, onRouteFrom: () -> Unit, onRouteTo: () -> Unit) {
    val station = detail.station
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        station.commune?.let {
            Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onRouteFrom, modifier = Modifier.weight(1f)) { Text("Desde aquí") }
            FilledTonalButton(onClick = onRouteTo, modifier = Modifier.weight(1f)) { Text("Hasta aquí") }
        }

        SectionCard(if (station.isTransfer) "Líneas (estación de combinación)" else "Línea") {
            detail.lines.filter { it.isOperational }.forEach { line ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LineBadge(line.id, line.colorArgb)
                    Column(Modifier.weight(1f)) {
                        Text(line.displayName, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "Terminales: ${detail.terminalNames[line.terminalA] ?: line.terminalA} / ${detail.terminalNames[line.terminalB] ?: line.terminalB}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (line.hasExpressService) {
                        val type = station.expressTypeOn(line.id)
                        if (type != null) ExpressTypeTag(type) else ExpressTypeTag(ExpressType.COMUN, text = "Sin expresa en este tramo", showLetter = false)
                    }
                }
            }
            detail.lines.filter { !it.isOperational }.forEach { line ->
                Text(
                    "Futura ${line.displayName} (${line.expectedOpening ?: "sin fecha"})",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        if (station.expressTypes.isNotEmpty()) {
            SectionCard("Ruta Expresa") {
                Text(
                    "En punta (L-V 06:00–09:00 y 18:00–21:00) los trenes Rojos paran en estaciones Rojas y Comunes, " +
                        "y los Verdes en Verdes y Comunes. Para ir de una Roja a una Verde hay que cambiar de tren en una Común.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }

        SectionCard("Servicios") {
            if (detail.info.services.isEmpty()) {
                Text("Sin servicios registrados todavía.", style = MaterialTheme.typography.bodyMedium)
            }
            detail.info.services.forEach { service ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(service.icon(), contentDescription = null)
                    Text(service.label, Modifier.padding(start = 8.dp))
                }
            }
            detail.info.notes.forEach { Text("• $it", style = MaterialTheme.typography.bodySmall) }
            if (detail.info.servicesAreProvisional) {
                ProvisionalNotice(
                    "Datos provisorios: bicicleteros Línea Cero, ascensores y Bibliometro aún no están verificados con Metro.",
                )
            }
        }

        SectionCard("Primer y último tren") {
            if (detail.info.hoursAreProvisional) {
                detail.info.hours.forEach { hours ->
                    Row {
                        Text(hours.dayType.label, Modifier.weight(1f))
                        Text("${hours.firstTrain.format(timeFormat)} – ${hours.lastTrain.format(timeFormat)}")
                    }
                }
                ProvisionalNotice(
                    "Horario general de la red (metro.cl). El paso exacto del primer y último tren por esta estación puede variar algunos minutos.",
                )
            } else {
                OfficialHours(detail)
            }
        }

        SectionCard("Ubicación") {
            Text(
                String.format(Locale.US, "%.5f, %.5f", station.geo.latitude, station.geo.longitude) +
                    " · celda ${station.grid.cell} del mapa",
                style = MaterialTheme.typography.bodyMedium,
            )
            if (station.isLocationApproximate) Text("Ubicación aproximada (estación futura).", style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Primer y último tren por línea y sentido, del horario oficial (GTFS de DTPM). */
@Composable
private fun OfficialHours(detail: StationDetail) {
    val byDirection = detail.info.hours.groupBy { it.line to it.towardsStationId }
    byDirection.entries.forEachIndexed { index, (key, hours) ->
        val (lineId, towards) = key
        val line = detail.lines.firstOrNull { it.id == lineId }
        Row(
            modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (line != null) LineBadge(line.id, line.colorArgb)
            Text(
                "Dirección ${towards?.let { detail.terminalNames[it] ?: it }.orEmpty()}",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        DayType.entries.forEach { day ->
            val times = hours.firstOrNull { it.dayType == day }
            Row {
                Text(day.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(
                    times?.let { "${it.firstTrain.format(timeFormat)} – ${it.lastTrain.format(timeFormat)}" } ?: "Sin dato",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (times == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
    val anyMissing = byDirection.values.any { hours -> DayType.entries.any { day -> hours.none { it.dayType == day } } }
    Text(
        "Horario oficial${detail.info.hoursSource?.let { ": $it" }.orEmpty()}. Son horas programadas: el tren puede pasar " +
            "un par de minutos antes o después." +
            if (anyMissing) " \"Sin dato\": el horario oficial no trae trenes con pasajeros aquí ese día; confírmalo en metro.cl." else "",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Suppress("DEPRECATION")
private fun StationService.icon(): ImageVector = when (this) {
    StationService.BICICLETERO_LINEA_CERO -> Icons.AutoMirrored.Filled.DirectionsBike
    StationService.INTERMODAL -> Icons.Filled.DirectionsBus
    StationService.ASCENSOR -> Icons.Filled.Accessible
    StationService.BIBLIOMETRO -> Icons.Filled.LocalLibrary
}
