package com.metrostgo.app.presentation.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrostgo.app.domain.assistant.StationMatcher
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.presentation.theme.BadgeShape
import com.metrostgo.app.presentation.theme.Ink
import com.metrostgo.app.presentation.theme.MetroTheme
import com.metrostgo.app.presentation.theme.NoticeShape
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
        topBar = {
            TopAppBar(
                title = { Text(title, style = MaterialTheme.typography.titleLarge) },
                navigationIcon = navigationIcon,
                actions = actions,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        content = content,
    )
}

/**
 * Insignia con el código de la línea en su color. El texto va en blanco o en tinta, el que tenga
 * más contraste (L2 amarilla, L4A celeste y L5 verde llevan tinta); los colores claros llevan
 * además un borde más oscuro para no perderse sobre blanco.
 */
@Composable
fun LineBadge(line: LineId, colorArgb: Long, modifier: Modifier = Modifier, size: Int = 28) {
    val color = Color(colorArgb)
    val text = lineBadgeTextColor(color)
    val border = if (contrast(color, Color.White) < 3f) BorderStroke(1.dp, lerp(color, Color.Black, 0.28f)) else null
    Box(
        modifier = modifier
            .height(size.dp)
            .widthIn(min = (size * 1.3f).dp)
            .background(color, BadgeShape)
            .then(if (border != null) Modifier.border(border, BadgeShape) else Modifier)
            .padding(horizontal = 6.dp)
            .semantics { contentDescription = "Línea ${line.code.removePrefix("L")}" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = line.code,
            color = text,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.46f).sp,
            lineHeight = (size * 0.5f).sp,
            maxLines = 1,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Blanco o tinta sobre [background], el que tenga más contraste. */
fun lineBadgeTextColor(background: Color): Color =
    if (contrast(background, Color.White) >= contrast(background, Ink)) Color.White else Ink

/** Razón de contraste WCAG entre dos colores opacos. */
fun contrast(a: Color, b: Color): Float {
    val la = a.luminance() + 0.05f
    val lb = b.luminance() + 0.05f
    return if (la > lb) la / lb else lb / la
}

@Composable
fun LineBadges(lineIds: Collection<LineId>, linesById: Map<LineId, MetroLine>, size: Int = 24) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        lineIds.sortedBy { it.ordinal }.forEach { id ->
            linesById[id]?.let { LineBadge(id, it.colorArgb, size = size) }
        }
    }
}

/** Colores de las rutas expresas: rojo y verde del diagrama de Metro, con contraste para la letra blanca. */
fun expressColor(type: ExpressType): Color = when (type) {
    ExpressType.ROJA -> Color(0xFFC8102E)
    ExpressType.VERDE -> Color(0xFF00875A)
    ExpressType.COMUN -> Color(0xFF5B6472)
}

/** Letra de la ruta: rojo y verde nunca se distinguen solo por el tono. */
fun expressLetter(type: ExpressType): String = when (type) {
    ExpressType.ROJA -> "R"
    ExpressType.VERDE -> "V"
    ExpressType.COMUN -> "C"
}

/** Cuadro con la letra R, V o C en el color de la ruta. */
@Composable
fun ExpressLetter(type: ExpressType, modifier: Modifier = Modifier, size: Int = 18) {
    Box(
        modifier = modifier.size(size.dp).background(expressColor(type), RoundedCornerShape(5.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            expressLetter(type),
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size * 0.6f).sp,
            lineHeight = (size * 0.6f).sp,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** Etiqueta de Ruta Expresa: letra en su color y texto en tinta sobre una superficie neutra. */
@Composable
fun ExpressTypeTag(type: ExpressType, modifier: Modifier = Modifier, text: String = type.label, showLetter: Boolean = true) {
    Row(
        modifier = modifier
            .background(MetroTheme.extras.surface2, BadgeShape)
            .padding(start = if (showLetter) 4.dp else 8.dp, end = 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (showLetter) ExpressLetter(type)
        Text(text = text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

/** Aviso visible para datos que aún no se han verificado. */
@Composable
fun ProvisionalNotice(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MetroTheme.extras.surface2, NoticeShape)
            .padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(Icons.Filled.Info, contentDescription = null, tint = MetroTheme.extras.muted, modifier = Modifier.size(18.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}

@Composable
fun SectionCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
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
