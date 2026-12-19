package com.metrostgo.app.presentation.route

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.SyncAlt
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedIconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.isGranted
import com.google.accompanist.permissions.rememberPermissionState
import com.metrostgo.app.alert.AlightingAlertService
import com.metrostgo.app.domain.model.AlertReadiness
import com.metrostgo.app.domain.model.BestCarSource
import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RecentRoute
import com.metrostgo.app.domain.model.RouteNotice
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.TransferReason
import com.metrostgo.app.domain.routing.RouteSort
import com.metrostgo.app.presentation.components.ExpressLetter
import com.metrostgo.app.presentation.components.LineBadge
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.ProvisionalNotice
import com.metrostgo.app.presentation.components.StationPickerDialog
import com.metrostgo.app.presentation.components.contrast
import com.metrostgo.app.presentation.components.formatClp
import com.metrostgo.app.presentation.components.formatMinutes
import com.metrostgo.app.presentation.map.MapGestures
import com.metrostgo.app.presentation.map.MapRouteHighlight
import com.metrostgo.app.presentation.map.MetroMap
import com.metrostgo.app.presentation.theme.BadgeShape
import com.metrostgo.app.presentation.theme.ButtonShape
import com.metrostgo.app.presentation.theme.MetroTheme
import com.metrostgo.app.presentation.theme.NoticeShape
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private enum class PickerTarget { ORIGIN, DESTINATION }

private val hourFormat = DateTimeFormatter.ofPattern("HH:mm")
private val dayFormat = DateTimeFormatter.ofPattern("EEE d", Locale.forLanguageTag("es-CL"))

/** "hoy", "mañana" o "el sáb 19", relativo a hoy. */
private fun dayLabel(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "hoy"
    today.plusDays(1) -> "mañana"
    else -> "el ${date.format(dayFormat)}"
}

/** "Hoy", "Mañana" o "Lun 21", para la píldora de salida. */
private fun chipDay(date: LocalDate, today: LocalDate = LocalDate.now()): String = when (date) {
    today -> "Hoy"
    today.plusDays(1) -> "Mañana"
    else -> date.format(dayFormat).replace(".", "").capitalized()
}

private fun String.capitalized(): String = replaceFirstChar { it.uppercase() }

private fun LocalDateTime.plusMinutesExact(minutes: Double): LocalDateTime = plusSeconds((minutes * 60).roundToLong())

private fun wholeMinutes(minutes: Double): Int = minutes.roundToInt().coerceAtLeast(1)

/** Caminata legible: "45 s", "1 min" o "1 min 20 s" (redondeado a 10 s). */
private fun formatWalk(minutes: Double): String {
    val seconds = ((minutes * 60) / 10).roundToInt() * 10
    return when {
        seconds < 60 -> "${seconds.coerceAtLeast(10)} s"
        seconds % 60 == 0 -> "${seconds / 60} min"
        else -> "${seconds / 60} min ${seconds % 60} s"
    }
}

private fun combinationsText(changes: Int): String = when (changes) {
    0 -> "Directo, sin combinaciones"
    1 -> "1 combinación"
    else -> "$changes combinaciones"
}

/**
 * Minutos desde la salida hasta que parte cada tren de la ruta: llegada al andén más la espera
 * media del tren que sirve. La suma completa es [RouteResult.totalMinutes].
 */
private fun boardMinutes(route: RouteResult): List<Double> = buildList {
    var clock = 0.0
    var wait = route.initialWaitMinutes
    for (segment in route.segments) {
        when (segment) {
            is RouteSegment.Ride -> {
                val board = clock + wait
                add(board)
                clock = board + segment.durationMinutes
                wait = 0.0
            }
            is RouteSegment.Transfer -> {
                clock += segment.walkMinutes
                wait = segment.waitMinutes
            }
        }
    }
}

/** Clave estable de una ruta para la lista: su recorrido. */
private fun RouteResult.key(): String = rides.joinToString("|") { "${it.line}:${it.fromStationId}>${it.toStationId}" }

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun RouteScreen(
    onOpenStation: (String) -> Unit,
    viewModel: RouteViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var picker by remember { mutableStateOf<PickerTarget?>(null) }
    var departurePicker by remember { mutableStateOf(false) }
    var fullMap by remember { mutableStateOf(false) }

    // POST_NOTIFICATIONS solo existe desde Android 13.
    val notificationPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        rememberPermissionState(Manifest.permission.POST_NOTIFICATIONS) { granted ->
            if (granted) viewModel.startAlert() else viewModel.onNotificationPermissionDenied()
        }
    } else {
        null
    }
    val startAlert = {
        if (notificationPermission == null || notificationPermission.status.isGranted) {
            viewModel.startAlert()
        } else {
            notificationPermission.launchPermissionRequest()
        }
    }
    val askCard: @Composable () -> Unit = {
        AskRouteCard(
            status = state.assistantStatus,
            isInterpreting = state.isInterpreting,
            answer = state.assistantAnswer,
            fewerTransfers = state.fewerTransfers,
            onAsk = viewModel::ask,
            onClearFewerTransfers = viewModel::clearFewerTransfers,
        )
    }

    MetroScaffold(title = "Planificar viaje") { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(key = "search") {
                SearchCard(
                    origin = state.origin,
                    destination = state.destination,
                    departure = state.departure,
                    expressMode = state.expressMode,
                    onPickOrigin = { picker = PickerTarget.ORIGIN },
                    onPickDestination = { picker = PickerTarget.DESTINATION },
                    onSwap = viewModel::swap,
                    onPickDeparture = { departurePicker = true },
                    onDepartureNow = { viewModel.setDeparture(null) },
                    onExpressMode = viewModel::setExpressMode,
                )
            }
            if (state.recentRoutes.isNotEmpty()) {
                item(key = "recents") { RecentsRow(state, onUse = viewModel::useRecent) }
            }

            val route = state.route
            if (route == null) item(key = "ask") { askCard() }
            if (state.isCalculating) {
                item(key = "progress") {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MetroTheme.extras.surface2,
                    )
                }
            }
            state.message?.let { message -> item(key = "message") { MessageBanner(message) } }

            if (route != null) {
                items(route.notices) { notice ->
                    RouteNoticeCard(notice, isNow = state.departure == null, originName = state.name(route.originId), stationName = state::name)
                }
                if (state.routes.size > 1) {
                    item(key = "sort") { SortPills(state.sort, viewModel::setSort) }
                }
                item(key = "route") {
                    RouteCard(
                        route = route,
                        state = state,
                        onSaveBestCar = viewModel::saveBestCar,
                        onOpenStation = onOpenStation,
                        modifier = Modifier.animateItem(),
                    ) {
                        AlertAction(state, route, onStart = startAlert, onStop = viewModel::stopAlert)
                    }
                }
                if (state.alternatives.isNotEmpty()) {
                    item(key = "alternatives-title") {
                        Text("Otras opciones", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(start = 4.dp))
                    }
                    items(state.alternatives, key = { "alt-" + it.key() }) { alternative ->
                        AlternativeCard(alternative, state, onClick = { viewModel.choose(alternative) }, modifier = Modifier.animateItem())
                    }
                } else if (route.lineChanges == 0 && !state.isCalculating) {
                    item(key = "direct") {
                        Text(
                            "Viaje directo, sin combinaciones: no hay una alternativa mejor.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                    }
                }
                item(key = "map") {
                    RouteMapCard(state, route, onFullscreen = { fullMap = true }, onOpenStation = onOpenStation)
                }
                item(key = "footnote") {
                    val times = if (state.timetableFeed != null) {
                        "Tiempos y esperas del horario oficial de Metro (${state.timetableFeed}); pueden cambiar con la demanda o un incidente."
                    } else {
                        "Tiempos estimados según la distancia entre estaciones."
                    }
                    ProvisionalNotice("$times Mejor vagón: estimado hasta que guardes tu propio dato.")
                }
                item(key = "ask") { askCard() }
            }
        }
    }

    state.alertBlocked?.let { reason ->
        AlertBlockedDialog(reason, onDismiss = viewModel::dismissAlertBlocked)
    }

    if (departurePicker) {
        DepartureDialog(
            initial = state.departure ?: LocalDateTime.now(),
            onDismiss = { departurePicker = false },
            onConfirm = {
                departurePicker = false
                viewModel.setDeparture(it)
            },
        )
    }

    val route = state.route
    if (fullMap && route != null) {
        FullscreenRouteMap(
            state = state,
            highlight = MapRouteHighlight.from(route),
            onStationClick = {
                fullMap = false
                onOpenStation(it)
            },
            onDismiss = { fullMap = false },
        )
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

// ---------- Búsqueda ----------

@Composable
private fun SearchCard(
    origin: Station?,
    destination: Station?,
    departure: LocalDateTime?,
    expressMode: ExpressMode,
    onPickOrigin: () -> Unit,
    onPickDestination: () -> Unit,
    onSwap: () -> Unit,
    onPickDeparture: () -> Unit,
    onDepartureNow: () -> Unit,
    onExpressMode: (ExpressMode) -> Unit,
) {
    var turns by remember { mutableIntStateOf(0) }
    val rotation by animateFloatAsState(targetValue = turns * 180f, label = "invertir")
    val ink = MaterialTheme.colorScheme.onSurface
    val dots = MetroTheme.extras.muted
    Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .weight(1f)
                        .drawBehind {
                            // Riel punteado entre el punto de origen y el de destino.
                            val x = 10.dp.toPx()
                            drawLine(
                                color = dots,
                                start = Offset(x, 38.dp.toPx()),
                                end = Offset(x, size.height - 38.dp.toPx()),
                                strokeWidth = 2.dp.toPx(),
                                cap = StrokeCap.Round,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 5.dp.toPx())),
                            )
                        },
                ) {
                    StationField("Desde", origin?.name, onPickOrigin) {
                        Box(Modifier.size(12.dp).border(2.5.dp, ink, CircleShape))
                    }
                    HorizontalDivider(Modifier.padding(start = 32.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    StationField("Hasta", destination?.name, onPickDestination) {
                        Icon(Icons.Filled.Place, contentDescription = null, tint = ink, modifier = Modifier.size(20.dp))
                    }
                }
                OutlinedIconButton(
                    onClick = {
                        turns++
                        onSwap()
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.padding(start = 8.dp).size(48.dp),
                ) {
                    Icon(Icons.Filled.SwapVert, contentDescription = "Invertir origen y destino", modifier = Modifier.rotate(rotation))
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val label = departure?.let { "${chipDay(it.toLocalDate())} · ${it.format(hourFormat)}" } ?: "Salir ahora"
                OutlinePill(label, onClick = onPickDeparture, leadingIcon = Icons.Filled.Schedule)
                if (departure != null) OutlinePill("Volver a ahora", onClick = onDepartureNow)
                ExpressPill(expressMode, onExpressMode)
            }
        }
    }
}

@Composable
private fun StationField(label: String, value: String?, onClick: () -> Unit, leading: @Composable () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(NoticeShape)
            .clickable(onClickLabel = "Elegir estación", role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(20.dp), contentAlignment = Alignment.Center) { leading() }
        Column(Modifier.padding(start = 12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MetroTheme.extras.muted)
            Text(
                value ?: "Elige una estación",
                style = MaterialTheme.typography.titleMedium,
                color = if (value == null) MetroTheme.extras.muted else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** Píldora de Ruta Expresa con menú: automática, siempre o nunca. */
@Composable
private fun ExpressPill(mode: ExpressMode, onChange: (ExpressMode) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = when (mode) {
        ExpressMode.AUTO -> "Expresa: automática"
        ExpressMode.ALWAYS -> "Expresa: siempre"
        ExpressMode.NEVER -> "Expresa: apagada"
    }
    Box {
        OutlinePill(
            label,
            onClick = { open = true },
            trailingIcon = Icons.Filled.ArrowDropDown,
            leading = {
                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Box(Modifier.size(8.dp).background(MetroTheme.extras.expressRed, CircleShape))
                    Box(Modifier.size(8.dp).background(MetroTheme.extras.expressGreen, CircleShape))
                }
            },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                Triple(ExpressMode.AUTO, "Automática", "Solo en horario punta, como opera Metro"),
                Triple(ExpressMode.ALWAYS, "Siempre", "Para planificar un viaje en punta"),
                Triple(ExpressMode.NEVER, "Apagada", "Todos los trenes paran en todas las estaciones"),
            ).forEach { (value, title, detail) ->
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(title, style = MaterialTheme.typography.titleSmall)
                            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    },
                    leadingIcon = {
                        if (value == mode) Icon(Icons.Filled.Check, contentDescription = "Elegida") else Spacer(Modifier.size(24.dp))
                    },
                    onClick = {
                        open = false
                        onChange(value)
                    },
                )
            }
        }
    }
}

@Composable
private fun RecentsRow(state: RouteUiState, onUse: (RecentRoute) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Recientes")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            state.recentRoutes.take(MAX_RECENTS).forEach { recent ->
                val active = recent.originId == state.origin?.id && recent.destinationId == state.destination?.id
                Pill(
                    text = "${state.name(recent.originId)} → ${state.name(recent.destinationId)}",
                    onClick = { onUse(recent) },
                    container = if (active) MaterialTheme.colorScheme.surface else MetroTheme.extras.surface2,
                    content = MaterialTheme.colorScheme.onSurface,
                    border = if (active) BorderStroke(1.5.dp, MaterialTheme.colorScheme.onSurface) else null,
                    leadingIcon = Icons.Filled.History,
                )
            }
        }
    }
}

private const val MAX_RECENTS = 6

@Composable
private fun SortPills(sort: RouteSort, onSort: (RouteSort) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionLabel("Ordenar por")
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            RouteSort.entries.forEach { option ->
                val selected = option == sort
                Pill(
                    text = option.label,
                    onClick = { onSort(option) },
                    selected = selected,
                    container = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                    content = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                    border = if (selected) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    leadingIcon = if (selected) Icons.Filled.Check else null,
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text.uppercase(Locale.forLanguageTag("es-CL")),
        style = MaterialTheme.typography.labelSmall,
        color = MetroTheme.extras.muted,
        modifier = Modifier.padding(start = 4.dp),
    )
}

/** Píldora de 40 dp: búsquedas recientes, orden y opciones de la búsqueda. */
@Composable
private fun Pill(
    text: String,
    onClick: () -> Unit,
    container: Color,
    content: Color,
    border: BorderStroke?,
    modifier: Modifier = Modifier,
    selected: Boolean? = null,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val interaction = if (selected != null) {
        Modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
    } else {
        Modifier.clickable(role = Role.Button, onClick = onClick)
    }
    Row(
        modifier = modifier
            .heightIn(min = 40.dp)
            .clip(CircleShape)
            .background(container)
            .then(if (border != null) Modifier.border(border, CircleShape) else Modifier)
            .then(interaction)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CompositionLocalProvider(LocalContentColor provides content) {
            leading?.invoke()
            leadingIcon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge, color = content, maxLines = 1)
            trailingIcon?.let { Icon(it, contentDescription = null, modifier = Modifier.size(18.dp)) }
        }
    }
}

@Composable
private fun OutlinePill(
    text: String,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null,
    trailingIcon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    Pill(
        text = text,
        onClick = onClick,
        container = MaterialTheme.colorScheme.surface,
        content = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        leading = leading,
    )
}

@Composable
private fun MessageBanner(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().background(MetroTheme.extras.surface2, NoticeShape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MetroTheme.extras.muted, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
    }
}

// ---------- Resultado ----------

@Composable
private fun Tag(text: String, strong: Boolean = false) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = if (strong) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        modifier = Modifier
            .background(if (strong) MaterialTheme.colorScheme.primary else MetroTheme.extras.surface2, BadgeShape)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/** Líneas en el orden del viaje: L4 › L1. */
@Composable
private fun LineSequence(route: RouteResult, state: RouteUiState, size: Int = 26) {
    val sequence = route.rides.map { it.line }.fold(mutableListOf<LineId>()) { acc, line ->
        if (acc.lastOrNull() != line) acc += line
        acc
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        sequence.forEachIndexed { index, id ->
            if (index > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MetroTheme.extras.muted, modifier = Modifier.size(16.dp))
            }
            state.linesById[id]?.let { LineBadge(id, it.colorArgb, size = size) }
        }
    }
}

private fun fareText(state: RouteUiState): String? {
    val fare = state.fare ?: return null
    val amount = fare.amountClp ?: return "Metro cerrado"
    return if (fare.profile == FareProfile.ADULTO) {
        val block = fare.block?.label?.removePrefix("Horario ")?.capitalized().orEmpty()
        "$block ${formatClp(amount)}".trim()
    } else {
        "${fare.profile.label} ${formatClp(amount)}"
    }
}

@Composable
private fun RouteCard(
    route: RouteResult,
    state: RouteUiState,
    onSaveBestCar: (RouteSegment.Ride, CarPosition) -> Unit,
    onOpenStation: (String) -> Unit,
    modifier: Modifier = Modifier,
    footer: @Composable () -> Unit,
) {
    val base = state.departure ?: route.calculatedAt
    val arrival = base.plusMinutesExact(route.totalMinutes)
    val advantages = RouteSort.advantages(route, state.routes)
    // Una sola ventaja junto a la etiqueta: la del orden elegido si la tiene.
    val advantage = advantages.firstOrNull { it == state.sort } ?: advantages.firstOrNull()
    Card(
        modifier = modifier.fillMaxWidth().animateContentSize(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Tag(if (state.chosenIndex != null) "Tu elección" else "Recomendada", strong = true)
                    advantage?.let { Tag(it.label) }
                }
                fareText(state)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.Bottom) {
                val minutes = wholeMinutes(route.totalMinutes)
                Row(
                    Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = "Unos $minutes minutos" },
                    verticalAlignment = Alignment.Bottom,
                ) {
                    Text("$minutes", style = MaterialTheme.typography.displaySmall, modifier = Modifier.alignByBaseline())
                    Text(" min", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, modifier = Modifier.alignByBaseline())
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Llegas a las", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(arrival.format(hourFormat), style = MaterialTheme.typography.headlineSmall)
                }
            }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LineSequence(route, state)
                if (route.expressActive) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        ExpressLetter(ExpressType.ROJA, size = 16)
                        ExpressLetter(ExpressType.VERDE, size = 16)
                        Text("Expresa activa", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            RouteMeta(route, Modifier.padding(top = 12.dp))
            HorizontalDivider(Modifier.padding(vertical = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Timeline(route, state, base, arrival, onSaveBestCar, onOpenStation)
            Spacer(Modifier.height(16.dp))
            footer()
        }
    }
}

@Composable
private fun RouteMeta(route: RouteResult, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            MetaItem(Icons.Filled.SwapHoriz, combinationsText(route.lineChanges))
            if (route.walkMinutes > 0.0) MetaItem(Icons.AutoMirrored.Filled.DirectionsWalk, "${formatWalk(route.walkMinutes)} a pie")
        }
        val expressChanges = route.expressTrainChanges.size
        if (expressChanges > 0) {
            MetaItem(Icons.Filled.SyncAlt, if (expressChanges == 1) "1 cambio de tren expreso" else "$expressChanges cambios de tren expreso")
        }
        route.originHeadwayMinutes?.let { headway ->
            Text(
                "Desde que llegas al andén: incluye ${formatMinutes(route.initialWaitMinutes)} de espera (pasa un tren cada ${formatMinutes(headway)}).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MetaItem(icon: ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 6.dp))
    }
}

/** Línea de tiempo vertical: subir, combinar, bajar. */
@Composable
private fun Timeline(
    route: RouteResult,
    state: RouteUiState,
    base: LocalDateTime,
    arrival: LocalDateTime,
    onSaveBestCar: (RouteSegment.Ride, CarPosition) -> Unit,
    onOpenStation: (String) -> Unit,
) {
    val boards = remember(route) { boardMinutes(route) }
    Column {
        var rideIndex = 0
        route.segments.forEach { segment ->
            when (segment) {
                is RouteSegment.Ride -> {
                    val index = rideIndex++
                    RideBlock(
                        ride = segment,
                        state = state,
                        boardTime = base.plusMinutesExact(boards[index]),
                        headway = if (index == 0) route.originHeadwayMinutes else null,
                        onSaveBestCar = { onSaveBestCar(segment, it) },
                        onOpenStation = onOpenStation,
                    )
                }
                is RouteSegment.Transfer -> TransferBlock(segment, state)
            }
        }
        EndBlock(state.name(route.destinationId), arrival, onClick = { onOpenStation(route.destinationId) })
    }
}

private val RailX = 14.dp
private val RailIndent = 36.dp

@Composable
private fun RideBlock(
    ride: RouteSegment.Ride,
    state: RouteUiState,
    boardTime: LocalDateTime,
    headway: Double?,
    onSaveBestCar: (CarPosition) -> Unit,
    onOpenStation: (String) -> Unit,
) {
    val line = state.linesById[ride.line] ?: return
    val color = Color(line.colorArgb)
    // Amarillo L2 y celeste L4A no alcanzan 3:1 sobre blanco: el riel lleva un borde más oscuro.
    val edge = if (contrast(color, Color.White) < 3f) lerp(color, Color.Black, 0.28f) else null
    val surface = MaterialTheme.colorScheme.surface
    var expanded by remember(ride) { mutableStateOf(false) }
    var carMenu by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = RailX.toPx()
                val top = 11.dp.toPx()
                if (edge != null) drawLine(edge, Offset(x, top), Offset(x, size.height), strokeWidth = 6.dp.toPx())
                drawLine(color, Offset(x, top), Offset(x, size.height), strokeWidth = 4.dp.toPx())
                drawCircle(surface, radius = 7.dp.toPx(), center = Offset(x, top))
                drawCircle(edge ?: color, radius = 7.dp.toPx(), center = Offset(x, top), style = Stroke(3.dp.toPx()))
            }
            .padding(start = RailIndent, bottom = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                state.name(ride.fromStationId),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).clickable(onClickLabel = "Ver estación") { onOpenStation(ride.fromStationId) },
            )
            Text(boardTime.format(hourFormat), style = MaterialTheme.typography.titleSmall)
        }
        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LineBadge(ride.line, line.colorArgb, size = 22)
            Text("Dirección ${state.name(ride.directionTerminalId)}", style = MaterialTheme.typography.titleSmall)
        }
        val specificTrain = ride.trainRoute == ExpressType.ROJA || ride.trainRoute == ExpressType.VERDE
        val stations = ride.stationIds.size - 1
        val detail = buildList {
            add(if (specificTrain) "${ride.stopIds.size - 1} paradas" else "$stations ${if (stations == 1) "estación" else "estaciones"}")
            add(formatMinutes(ride.durationMinutes))
            headway?.let { add("trenes cada ${formatMinutes(it)}") }
        }.joinToString(" · ")
        Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))

        ride.trainRoute?.let { ExpressNote(it, ride) }

        val intermediates = ride.stationIds.drop(1).dropLast(1)
        if (intermediates.isNotEmpty()) {
            val skipped = if (specificTrain) ride.skippedStationIds.size else 0
            Row(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .heightIn(min = 40.dp)
                    .clip(NoticeShape)
                    .clickable(role = Role.Button) { expanded = !expanded },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val count = "${intermediates.size} ${if (intermediates.size == 1) "estación" else "estaciones"}"
                Text(
                    (if (expanded) "Ocultar " else "Ver ") + count + if (skipped > 0) " · $skipped sin parada" else "",
                    style = MaterialTheme.typography.labelLarge,
                )
                Icon(if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                    intermediates.forEach { id -> IntermediateStation(id, ride, state) }
                }
            }
        }

        ride.recommendedCar?.let { car ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Train, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                Text(
                    "Mejor vagón: ${car.label}",
                    modifier = Modifier.padding(start = 6.dp).weight(1f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Box {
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

/** Qué tren tomar con Ruta Expresa, siempre con su letra. */
@Composable
private fun ExpressNote(type: ExpressType, ride: RouteSegment.Ride) {
    val skipped = ride.skippedStationIds.size
    val text = when (type) {
        ExpressType.COMUN -> "Sirve cualquier tren, Ruta Roja o Verde: sube al primero que llegue."
        ExpressType.ROJA, ExpressType.VERDE -> {
            val base = "Toma un tren de ${type.label} (letrero ${if (type == ExpressType.ROJA) "rojo" else "verde"})"
            if (skipped > 0) "$base: pasa sin detenerse por $skipped ${if (skipped == 1) "estación" else "estaciones"}." else "$base."
        }
    }
    Row(
        modifier = Modifier.padding(top = 8.dp).fillMaxWidth().background(MetroTheme.extras.surface2, NoticeShape).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (type == ExpressType.COMUN) {
                ExpressLetter(ExpressType.ROJA)
                ExpressLetter(ExpressType.VERDE)
            } else {
                ExpressLetter(type)
            }
        }
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Estación intermedia; marca las que tu tren pasa sin detenerse o que atiende solo una ruta. */
@Composable
private fun IntermediateStation(id: String, ride: RouteSegment.Ride, state: RouteUiState) {
    val muted = MetroTheme.extras.muted
    val note: Pair<ExpressType?, String>? = when (ride.trainRoute) {
        ExpressType.ROJA, ExpressType.VERDE -> if (id in ride.stopIds) null else null to "sin parada"
        ExpressType.COMUN -> state.stationsById[id]?.expressTypeOn(ride.line)
            ?.takeIf { it != ExpressType.COMUN }
            ?.let { it to "solo ${it.label}" }
        null -> null
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            state.name(id),
            style = MaterialTheme.typography.bodySmall,
            color = if (note == null) MaterialTheme.colorScheme.onSurface else muted,
        )
        if (note != null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                note.first?.let { ExpressLetter(it, size = 14) }
                Text(note.second, style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
    }
}

@Composable
private fun TransferBlock(transfer: RouteSegment.Transfer, state: RouteUiState) {
    val dots = MetroTheme.extras.muted
    val surface2 = MetroTheme.extras.surface2
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = RailX.toPx()
                drawLine(
                    color = dots,
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(1f, 6.dp.toPx())),
                )
            }
            .padding(top = 2.dp, bottom = 16.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.width(RailX * 2), contentAlignment = Alignment.Center) {
            Box(Modifier.size(24.dp).background(surface2, CircleShape), contentAlignment = Alignment.Center) {
                Icon(
                    if (transfer.reason == TransferReason.LINE_CHANGE) Icons.AutoMirrored.Filled.DirectionsWalk else Icons.Filled.SyncAlt,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
        Column(Modifier.padding(start = RailIndent - RailX * 2)) {
            when (transfer.reason) {
                TransferReason.LINE_CHANGE -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Combina en ${state.name(transfer.stationId)} a", style = MaterialTheme.typography.titleSmall)
                        state.linesById[transfer.toLine]?.let { LineBadge(transfer.toLine, it.colorArgb, size = 20) }
                    }
                    val detail = if (transfer.walkMinutes > 0.0) {
                        "Unos ${formatMinutes(transfer.durationMinutes)}: ${formatWalk(transfer.walkMinutes)} caminando y ${formatMinutes(transfer.waitMinutes)} de espera en el andén"
                    } else {
                        "Unos ${formatMinutes(transfer.durationMinutes)} de espera en el andén"
                    }
                    Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TransferReason.EXPRESS_TRAIN_CHANGE -> {
                    Text("Cambia de tren en ${state.name(transfer.stationId)} (estación Común)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Bájate del tren ${transfer.fromTrainRoute?.label ?: ""} y espera uno de ${transfer.toTrainRoute?.label ?: ""} " +
                            "en el mismo andén (unos ${formatMinutes(transfer.durationMinutes)}).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun EndBlock(name: String, arrival: LocalDateTime, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(RailX * 2), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Place, contentDescription = null, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(22.dp))
        }
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier
                .padding(start = RailIndent - RailX * 2)
                .weight(1f)
                .clickable(onClickLabel = "Ver estación", onClick = onClick),
        )
        Text(arrival.format(hourFormat), style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun AlertAction(state: RouteUiState, route: RouteResult, onStart: () -> Unit, onStop: () -> Unit) {
    val extras = MetroTheme.extras
    when {
        state.alertActive -> Button(
            onClick = onStop,
            shape = ButtonShape,
            colors = ButtonDefaults.buttonColors(containerColor = extras.successContainer, contentColor = extras.onSuccessContainer),
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) {
            Icon(Icons.Filled.NotificationsActive, contentDescription = null)
            Text("Alerta activa · toca para detenerla", Modifier.padding(start = 8.dp))
        }
        state.departure == null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Button(onClick = onStart, shape = ButtonShape, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Icon(Icons.Filled.NotificationsActive, contentDescription = null)
                Text("Iniciar viaje con alerta de bajada", Modifier.padding(start = 8.dp))
            }
            val stops = state.preferences.alertStopsBefore
            val destination = state.name(route.destinationId)
            Text(
                if (stops == 0) "Te avisamos al llegar a $destination." else "Te avisamos $stops parada${if (stops > 1) "s" else ""} antes de $destination.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> Text(
            "La alerta de bajada se activa al salir: elige \"Salir ahora\" cuando vayas a subir al tren.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Alternativa plana con borde: tocarla la sube a la tarjeta principal. */
@Composable
private fun AlternativeCard(route: RouteResult, state: RouteUiState, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val base = state.departure ?: route.calculatedAt
    val arrival = base.plusMinutesExact(route.totalMinutes)
    val minutes = wholeMinutes(route.totalMinutes)
    OutlinedCard(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.outlinedCardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.Bottom) {
                    Text("$minutes", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.alignByBaseline())
                    Text(" min", style = MaterialTheme.typography.titleSmall, modifier = Modifier.alignByBaseline())
                }
                Text("Llegas ${arrival.format(hourFormat)}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LineSequence(route, state, size = 22)
                val meta = buildList {
                    add(if (route.lineChanges == 1) "1 comb." else "${route.lineChanges} comb.")
                    if (route.walkMinutes > 0.0) add("${formatWalk(route.walkMinutes)} a pie")
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val advantages = RouteSort.advantages(route, state.routes)
            if (advantages.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { advantages.forEach { Tag(it.label) } }
            }
        }
    }
}

@Composable
private fun RouteMapCard(state: RouteUiState, route: RouteResult, onFullscreen: () -> Unit, onOpenStation: (String) -> Unit) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Mapa del viaje", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            MetroMap(
                lines = state.lines,
                stations = state.stations,
                highlight = MapRouteHighlight.from(route),
                showFutureLines = false,
                schematic = state.preferences.schematicMap,
                showGrid = false,
                showZoomControls = false,
                gestures = MapGestures.TWO_FINGERS,
                onFullscreen = onFullscreen,
                onStationClick = { onOpenStation(it.id) },
                modifier = Modifier.fillMaxWidth().height(260.dp).clip(NoticeShape),
            )
            Text(
                "Usa dos dedos para mover el mapa, o ábrelo en pantalla completa.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}

@Composable
private fun RouteNoticeCard(notice: RouteNotice, isNow: Boolean, originName: String, stationName: (String) -> String) {
    val closingStyle = notice !is RouteNotice.HolidayNoExpress
    val text = when (notice) {
        is RouteNotice.MetroClosed -> {
            val day = dayLabel(notice.opensAt.toLocalDate())
            val whenText = if (isNow) "ahora" else "a esa hora"
            val opens = "El Metro está cerrado $whenText. Abre $day a las ${notice.opensAt.toLocalTime().format(hourFormat)}"
            notice.firstTrain?.let { "$opens y tu primer tren pasa por $originName a las ${it.toLocalTime().format(hourFormat)}." } ?: "$opens."
        }
        is RouteNotice.MissesLastTrain ->
            "Podrías no alcanzar el último tren: según el horario oficial, el último de la ${notice.line.code} en tu dirección " +
                "pasa por ${stationName(notice.stationId)} a las ${notice.lastDeparture.format(hourFormat)} y llegarías después."
        is RouteNotice.LastTrainSoon ->
            "Alcanzas por poco el último tren de la ${notice.line.code} en ${stationName(notice.stationId)} " +
                "(${notice.lastDeparture.format(hourFormat)}): sal a más tardar a las ${notice.leaveBy.format(hourFormat)}."
        is RouteNotice.ArrivesAfterClosing ->
            "Llegarías después del cierre (${notice.closingTime.format(hourFormat)}). Es probable que no alcances el último tren."
        is RouteNotice.ClosingSoon ->
            "Viajas cerca del cierre (${notice.closingTime.format(hourFormat)}): puede que no alcances todas las combinaciones."
        is RouteNotice.HolidayNoExpress ->
            "${if (isNow) "Hoy es" else "Ese día es"} feriado (${notice.holidayName}): no hay Ruta Expresa."
    }
    val extras = MetroTheme.extras
    val container = if (closingStyle) extras.dangerContainer else extras.warningContainer
    val content = if (closingStyle) extras.onDangerContainer else extras.onWarningContainer
    Row(
        modifier = Modifier.fillMaxWidth().background(container, NoticeShape).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(if (closingStyle) Icons.Filled.NightsStay else Icons.Filled.EventBusy, contentDescription = null, tint = content)
        Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = content)
    }
}

@Composable
private fun AlertBlockedDialog(reason: AlertReadiness, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val message = when (reason) {
        AlertReadiness.ALERT_CHANNEL_DISABLED ->
            "Silenciaste las notificaciones de \"Alerta de bajada\". Actívalas para que la alerta pueda sonar."
        else -> "Las notificaciones de la app están desactivadas, así que la alerta de bajada no podría avisarte."
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("La alerta no podría sonar") },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = {
                onDismiss()
                val intent = if (reason == AlertReadiness.ALERT_CHANNEL_DISABLED) {
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, AlightingAlertService.CHANNEL_ALERT)
                } else {
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                }
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }) { Text("Abrir ajustes") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Elige día (hoy y los 6 siguientes) y hora de salida. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DepartureDialog(initial: LocalDateTime, onDismiss: () -> Unit, onConfirm: (LocalDateTime) -> Unit) {
    val today = LocalDate.now()
    val initialDate = initial.toLocalDate().takeIf { !it.isBefore(today) && !it.isAfter(today.plusDays(6)) } ?: today
    var date by remember { mutableStateOf(initialDate) }
    val timeState = rememberTimePickerState(initialHour = initial.hour, initialMinute = initial.minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Hora de salida") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (0L..6L).map { today.plusDays(it) }.forEach { day ->
                        FilterChip(
                            selected = day == date,
                            onClick = { date = day },
                            label = { Text(dayLabel(day, today).removePrefix("el ").capitalized()) },
                        )
                    }
                }
                TimePicker(state = timeState)
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(date.atTime(LocalTime.of(timeState.hour, timeState.minute))) }) { Text("Listo") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Mapa de la ruta a pantalla completa, con arrastre de un dedo y controles de zoom. */
@Composable
private fun FullscreenRouteMap(
    state: RouteUiState,
    highlight: MapRouteHighlight,
    onStationClick: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Card(Modifier.fillMaxSize(), shape = RoundedCornerShape(0.dp)) {
            Box(Modifier.fillMaxSize()) {
                MetroMap(
                    lines = state.lines,
                    stations = state.stations,
                    highlight = highlight,
                    showFutureLines = false,
                    schematic = state.preferences.schematicMap,
                    showGrid = false,
                    showZoomControls = true,
                    gestures = MapGestures.FULL,
                    onStationClick = { onStationClick(it.id) },
                    modifier = Modifier.fillMaxSize(),
                )
                FilledTonalIconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.TopEnd).padding(12.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "Cerrar mapa")
                }
            }
        }
    }
}
