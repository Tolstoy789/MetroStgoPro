package com.metrostgo.app.presentation.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Inclinación de los nombres, como en los diagramas de los trenes. */
private const val LABEL_ANGLE_DEGREES = -40f

/** Rojo y verde de los puntos de Ruta Expresa del diagrama del tren. */
private val ExpressRed = Color(0xFFE3000B)
private val ExpressGreen = Color(0xFF1E9E4A)

/**
 * Vista lineal de la red, como el diagrama sobre las puertas de los trenes: una franja por
 * línea con su número, las estaciones en orden y, en cada una, el color de Ruta Expresa
 * (rojo, verde o blanco si paran todos), las combinaciones con el distintivo de la otra línea,
 * las conexiones intermodales y el nombre inclinado. Cada franja se desplaza de lado; un toque
 * en una estación llama a [onStationClick].
 */
@Composable
fun LinearLinesView(
    lines: List<MetroLine>,
    stations: List<Station>,
    intermodalIds: Set<String>,
    modifier: Modifier = Modifier,
    selectedStationId: String? = null,
    showFutureLines: Boolean = false,
    onStationClick: (Station) -> Unit = {},
) {
    val stationsById = remember(stations) { stations.associateBy { it.id } }
    val linesById = remember(lines) { lines.associateBy { it.id } }
    val visibleLines = remember(lines, showFutureLines) {
        lines.filter { it.isOperational || showFutureLines }.sortedBy { it.id.ordinal }
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(vertical = 8.dp),
    ) {
        item { ExpressLegend(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) }
        items(visibleLines, key = { it.id.name }) { line ->
            LineStrip(
                line = line,
                stationsById = stationsById,
                linesById = linesById,
                intermodalIds = intermodalIds,
                selectedStationId = selectedStationId,
                onStationClick = onStationClick,
            )
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
        }
    }
}

@Composable
private fun ExpressLegend(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            LegendDot(ExpressRed, "Ruta Roja")
            LegendDot(ExpressGreen, "Ruta Verde")
            LegendDot(Color.White, "Paran todos")
        }
        Text(
            "Ruta Expresa en L2, L4 y L5, lunes a viernes en punta. Desliza cada línea de lado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(12.dp)
                .background(MaterialTheme.colorScheme.onSurface, CircleShape)
                .padding(2.dp)
                .background(color, CircleShape),
        )
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}

/** Una línea: su número a la izquierda y la franja con las estaciones, desplazable de lado. */
@Composable
private fun LineStrip(
    line: MetroLine,
    stationsById: Map<String, Station>,
    linesById: Map<LineId, MetroLine>,
    intermodalIds: Set<String>,
    selectedStationId: String?,
    onStationClick: (Station) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer(cacheSize = 64)
    val busPainter = rememberVectorPainter(Icons.Filled.DirectionsBus)
    val lineColor = Color(line.colorArgb)
    val stations = remember(line, stationsById) { line.stationIds.mapNotNull(stationsById::get) }
    val nameStyle = remember(colors.onSurface) {
        TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onSurface)
    }

    val spacing = 64.dp
    val endPadding = 28.dp
    val barTop = 64.dp
    val barHeight = 14.dp
    // Alto: lo que baja el nombre más largo, inclinado.
    val labelDrop = remember(stations, nameStyle, density) {
        val angle = Math.toRadians(abs(LABEL_ANGLE_DEGREES).toDouble())
        val longest = stations.maxOfOrNull { textMeasurer.measure(it.name, nameStyle).size.width } ?: 0
        with(density) { (longest * sin(angle)).toFloat().toDp() } + 24.dp
    }
    // A la izquierda cabe el nombre inclinado de la primera estación.
    val sidePadding = remember(stations, nameStyle, density) {
        val angle = Math.toRadians(abs(LABEL_ANGLE_DEGREES).toDouble())
        val first = stations.firstOrNull()?.let { textMeasurer.measure(it.name, nameStyle).size.width } ?: 0
        maxOf(with(density) { (first * cos(angle)).toFloat().toDp() } + 8.dp, endPadding)
    }
    val stripWidth = sidePadding + endPadding + spacing * (stations.size - 1).coerceAtLeast(0)
    val stripHeight = barTop + barHeight + labelDrop

    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.padding(start = 12.dp, top = barTop - 14.dp).width(52.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(44.dp).background(lineColor.copy(alpha = if (line.isOperational) 1f else 0.55f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    line.id.code.removePrefix("L"),
                    color = if (lineColor.luminance() > 0.45f) Color(0xFF231918) else Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = if (line.id.code.length > 2) 15.sp else 20.sp,
                )
            }
            if (!line.isOperational) {
                Text("Futura", style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
        Box(Modifier.horizontalScroll(rememberScrollState())) {
            Canvas(
                modifier = Modifier
                    .width(stripWidth)
                    .height(stripHeight)
                    .semantics { contentDescription = "${line.displayName}: ${stations.joinToString { it.name }}" }
                    .pointerInput(stations) {
                        detectTapGestures { tap ->
                            val step = spacing.toPx()
                            val index = ((tap.x - sidePadding.toPx()) / step).roundToInt()
                            val station = stations.getOrNull(index) ?: return@detectTapGestures
                            if (abs(tap.x - (sidePadding.toPx() + index * step)) <= step / 2) onStationClick(station)
                        }
                    },
            ) {
                val step = spacing.toPx()
                val left = sidePadding.toPx()
                val barCenter = barTop.toPx() + barHeight.toPx() / 2
                val barAlpha = if (line.isOperational) 1f else 0.55f

                // Franja de la línea, con puntas redondeadas como en el diagrama.
                drawRoundRect(
                    color = lineColor.copy(alpha = barAlpha),
                    topLeft = Offset(left - barHeight.toPx(), barTop.toPx()),
                    size = Size(step * (stations.size - 1) + barHeight.toPx() * 2, barHeight.toPx()),
                    cornerRadius = CornerRadius(barHeight.toPx() / 2, barHeight.toPx() / 2),
                )

                stations.forEachIndexed { index, station ->
                    val center = Offset(left + index * step, barCenter)
                    val otherLines = station.lines.filter { it != line.id }.sortedBy { it.ordinal }
                    val isTransfer = otherLines.isNotEmpty()

                    // Punto de la estación: negro con centro blanco en combinaciones; si no, el color de expresa.
                    if (isTransfer) {
                        drawCircle(Color(0xFF231918), radius = 9.dp.toPx(), center = center)
                        drawCircle(Color.White, radius = 4.5.dp.toPx(), center = center)
                    } else {
                        val fill = when (station.expressTypeOn(line.id)) {
                            ExpressType.ROJA -> ExpressRed
                            ExpressType.VERDE -> ExpressGreen
                            else -> Color.White
                        }
                        drawCircle(Color.White, radius = 6.5.dp.toPx(), center = center)
                        drawCircle(fill, radius = 5.dp.toPx(), center = center)
                        if (fill == Color.White) {
                            drawCircle(Color(0xFF231918).copy(alpha = 0.35f), radius = 5.dp.toPx(), center = center, style = Stroke(1.dp.toPx()))
                        }
                    }
                    if (station.id == selectedStationId) {
                        drawCircle(colors.primary, radius = 13.dp.toPx(), center = center, style = Stroke(2.5.dp.toPx()))
                    }

                    // Sobre la franja: distintivos de las otras líneas y, más arriba, la conexión intermodal.
                    var iconsTop = barTop.toPx() - 6.dp.toPx()
                    if (isTransfer) {
                        val badgeRadius = 10.dp.toPx()
                        val y = iconsTop - badgeRadius
                        otherLines.forEachIndexed { i, other ->
                            val x = center.x + (i - (otherLines.size - 1) / 2f) * badgeRadius * 2.2f
                            val otherColor = linesById[other]?.colorArgb?.let(::Color) ?: colors.onSurface
                            drawLineBadge(other.code, Offset(x, y), badgeRadius, otherColor, textMeasurer)
                        }
                        iconsTop = y - badgeRadius - 4.dp.toPx()
                    }
                    if (station.id in intermodalIds) {
                        val iconSize = 16.dp.toPx()
                        translate(left = center.x - iconSize / 2, top = iconsTop - iconSize) {
                            with(busPainter) {
                                draw(Size(iconSize, iconSize), colorFilter = ColorFilter.tint(colors.onSurface))
                            }
                        }
                    }

                    drawStationName(station.name, center, barHeight.toPx(), nameStyle, textMeasurer)
                }
            }
        }
    }
}

/** Círculo de color con el código de una línea (por ejemplo "4A"). */
private fun DrawScope.drawLineBadge(code: String, center: Offset, radius: Float, color: Color, textMeasurer: TextMeasurer) {
    drawCircle(color, radius = radius, center = center)
    val textColor = if (color.luminance() > 0.45f) Color(0xFF231918) else Color.White
    val layout = textMeasurer.measure(
        code.removePrefix("L"),
        TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textColor),
    )
    drawText(layout, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f))
}

/** Nombre inclinado bajo la franja, terminando bajo la estación (como en el diagrama del tren). */
private fun DrawScope.drawStationName(
    name: String,
    station: Offset,
    barHeight: Float,
    style: TextStyle,
    textMeasurer: TextMeasurer,
) {
    val layout = textMeasurer.measure(name, style)
    val anchor = Offset(station.x + 4.dp.toPx(), station.y + barHeight / 2 + 6.dp.toPx())
    rotate(degrees = LABEL_ANGLE_DEGREES, pivot = anchor) {
        drawText(layout, topLeft = Offset(anchor.x - layout.size.width, anchor.y))
    }
}
