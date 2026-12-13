package com.metrostgo.app.presentation.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.assistant.StationMatcher
import com.metrostgo.app.domain.model.Station
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

/** Scaffold de cada pantalla. No aplica insets inferiores: los maneja la barra de navegación. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetroScaffold(
    title: String,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(title) }, navigationIcon = navigationIcon, actions = actions) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        content = content,
    )
}

/** Círculo con el código de la línea en su color. */
@Composable
fun LineBadge(line: LineId, colorArgb: Long, modifier: Modifier = Modifier, size: Int = 28) {
    Box(
        modifier = modifier.size(size.dp).background(Color(colorArgb), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = line.code,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.38f).sp,
            maxLines = 1,
        )
    }
}

@Composable
fun LineBadges(lineIds: Collection<LineId>, linesById: Map<LineId, MetroLine>, size: Int = 24) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lineIds.sortedBy { it.ordinal }.forEach { id ->
            linesById[id]?.let { LineBadge(id, it.colorArgb, size = size) }
        }
    }
}

/** Colores de las rutas expresas: rojo y verde del diagrama de Metro. */
fun expressColor(type: ExpressType): Color = when (type) {
    ExpressType.ROJA -> Color(0xFFD32F2F)
    ExpressType.VERDE -> Color(0xFF2E7D32)
    ExpressType.COMUN -> Color(0xFF616161)
}

@Composable
fun ExpressTypeTag(type: ExpressType, modifier: Modifier = Modifier, text: String = type.label) {
    Text(
        text = text,
        color = Color.White,
        style = MaterialTheme.typography.labelMedium,
        modifier = modifier
            .background(expressColor(type), RoundedCornerShape(50))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

/** Aviso visible para datos que aún no se han verificado. */
@Composable
fun ProvisionalNotice(text: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
}

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

/** Diálogo de búsqueda de estación: tolera tildes, errores de tipeo y apodos ("usach"). Favoritas primero. */
@Composable
fun StationPickerDialog(
    title: String,
    stations: List<Station>,
    linesById: Map<LineId, MetroLine>,
    favoriteIds: Set<String>,
    onDismiss: () -> Unit,
    onPick: (Station) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val operational = remember(stations) { stations.filter { it.isOperational } }
    val matcher = remember(operational) { StationMatcher(operational) }
    // Sin texto: favoritas primero y por nombre. Con texto: búsqueda tolerante (tildes, errores, apodos).
    val filtered = remember(query, operational, favoriteIds) {
        if (query.isBlank()) {
            operational.sortedWith(compareBy({ it.id !in favoriteIds }, { it.name }))
        } else {
            matcher.search(query).map { it.station }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Buscar estación") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                LazyColumn(Modifier.heightIn(max = 380.dp).padding(top = 8.dp)) {
                    items(filtered, key = { it.id }) { station ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(station) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (station.id in favoriteIds) {
                                Icon(
                                    Icons.Filled.Star,
                                    contentDescription = "Favorita",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(station.name, modifier = Modifier.weight(1f).padding(start = 6.dp))
                            LineBadges(station.lines, linesById, size = 20)
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

private val clpFormat: NumberFormat = NumberFormat.getIntegerInstance(Locale.forLanguageTag("es-CL"))

fun formatClp(amount: Int): String = "$" + clpFormat.format(amount)

fun formatDistance(meters: Double): String =
    if (meters < 1000) "${(meters / 10).roundToInt() * 10} m" else String.format(Locale.forLanguageTag("es-CL"), "%.1f km", meters / 1000)

fun formatMinutes(minutes: Double): String = "${minutes.roundToInt().coerceAtLeast(1)} min"
