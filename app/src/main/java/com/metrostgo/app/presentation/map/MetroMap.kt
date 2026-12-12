package com.metrostgo.app.presentation.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrostgo.app.domain.model.GridPosition
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Tamaño del "mundo" del mapa: la proporción respeta la geografía (~20 km × 27 km). */
private const val WORLD_WIDTH = 1000f
private const val WORLD_HEIGHT = 1350f
private const val WORLD_PADDING = 48f
private const val MAX_ZOOM_OVER_FIT = 12f
private const val LABEL_ZOOM_OVER_FIT = 2.4f

/** Posición en el mundo del mapa de una estación (a partir de su [GridPosition] normalizada). */
private fun Station.worldPosition(): Offset =
    Offset(WORLD_PADDING + grid.x * WORLD_WIDTH, WORLD_PADDING + grid.y * WORLD_HEIGHT)

private val worldBounds = Rect(0f, 0f, WORLD_WIDTH + 2 * WORLD_PADDING, WORLD_HEIGHT + 2 * WORLD_PADDING)

/** Cache de textos medidos: alcanza para todos los nombres de estación y la grilla (el valor por defecto es 8). */
private const val LABEL_CACHE_SIZE = 256

/** Cómo responde el mapa a los gestos. */
enum class MapGestures {
    /** Un dedo arrastra y dos hacen zoom: para el mapa a pantalla completa. */
    FULL,

    /**
     * Solo dos dedos mueven o hacen zoom; con un dedo se desplaza la pantalla que contiene el mapa.
     * Para mapas dentro de listas con scroll.
     */
    TWO_FINGERS,
}

/**
 * Mapa esquemático vectorial de la red dibujado 100 % con [Canvas]: no usa imágenes, así que
 * se ve nítido con cualquier zoom.
 *
 * - Pinch-to-zoom y arrastre (pan); doble toque acerca. Con [MapGestures.TWO_FINGERS] el arrastre
 *   requiere dos dedos, para no secuestrar el scroll de la pantalla.
 * - Toque sobre una estación llama a [onStationClick].
 * - [highlight] resalta una ruta y atenúa el resto de la red.
 * - Las líneas futuras (L7, L8, L9) se dibujan punteadas.
 * - Grilla de referencia A1–H8.
 */
@Composable
fun MetroMap(
    lines: List<MetroLine>,
    stations: List<Station>,
    modifier: Modifier = Modifier,
    highlight: MapRouteHighlight? = null,
    selectedStationId: String? = null,
    showFutureLines: Boolean = true,
    showGrid: Boolean = true,
    showZoomControls: Boolean = true,
    gestures: MapGestures = MapGestures.FULL,
    onFullscreen: (() -> Unit)? = null,
    onStationClick: (Station) -> Unit = {},
) {
    val stationsById = remember(stations) { stations.associateBy { it.id } }
    val linesById = remember(lines) { lines.associateBy { it.id } }
    val textMeasurer = rememberTextMeasurer(cacheSize = LABEL_CACHE_SIZE)
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme

    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    fun fitScaleFor(rect: Rect): Float =
        if (viewport == IntSize.Zero) 1f else min(viewport.width / rect.width, viewport.height / rect.height)

    val baseFitScale = fitScaleFor(worldBounds)

    fun fitTo(rect: Rect) {
        if (viewport == IntSize.Zero) return
        val base = fitScaleFor(worldBounds)
        val newScale = fitScaleFor(rect).coerceIn(base, base * MAX_ZOOM_OVER_FIT)
        scale = newScale
        offset = Offset(viewport.width / 2f, viewport.height / 2f) - rect.center * newScale
    }

    fun zoomAround(pivot: Offset, factor: Float) {
        val base = fitScaleFor(worldBounds)
        val newScale = (scale * factor).coerceIn(base * 0.8f, base * MAX_ZOOM_OVER_FIT)
        offset = pivot - (pivot - offset) * (newScale / scale)
        scale = newScale
    }

    // Encuadre inicial y cada vez que cambia la ruta resaltada.
    LaunchedEffect(viewport, highlight) {
        if (viewport == IntSize.Zero) return@LaunchedEffect
        val ids = highlight?.allStationIds.orEmpty()
        if (ids.isEmpty()) {
            fitTo(worldBounds)
        } else {
            val points = ids.mapNotNull { stationsById[it]?.worldPosition() }
            val margin = 70f
            fitTo(
                Rect(
                    left = points.minOf { it.x } - margin,
                    top = points.minOf { it.y } - margin,
                    right = points.maxOf { it.x } + margin,
                    bottom = points.maxOf { it.y } + margin,
                ),
            )
        }
    }

    val hitRadiusPx = with(density) { 22.dp.toPx() }

    Box(modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { viewport = it }
                .semantics { contentDescription = "Mapa esquemático del Metro de Santiago" }
                .pointerInput(gestures) {
                    val onTransform: (Offset, Offset, Float) -> Unit = { centroid, pan, zoom ->
                        zoomAround(centroid, zoom)
                        offset += pan
                    }
                    when (gestures) {
                        MapGestures.FULL -> detectTransformGestures { centroid, pan, zoom, _ -> onTransform(centroid, pan, zoom) }
                        MapGestures.TWO_FINGERS -> detectTwoFingerTransformGestures(onTransform)
                    }
                }
                .pointerInput(stations, showFutureLines) {
                    detectTapGestures(
                        onDoubleTap = { zoomAround(it, 2f) },
                        onTap = { tap ->
                            val nearest = stations
                                .filter { it.isOperational || showFutureLines }
                                .minByOrNull { (it.worldPosition() * scale + offset - tap).getDistance() }
                            if (nearest != null &&
                                (nearest.worldPosition() * scale + offset - tap).getDistance() <= hitRadiusPx
                            ) {
                                onStationClick(nearest)
                            }
                        },
                    )
                },
        ) {
            val palette = MapPalette(
                background = colors.surface,
                onBackground = colors.onSurface,
                gridColor = colors.outline,
                selection = colors.primary,
            )
            drawRect(palette.background)
            val zoomOverFit = scale / baseFitScale
            val widthFactor = sqrt(zoomOverFit).coerceIn(1f, 3f)
            val lineWidth = 4.dp.toPx() * widthFactor
            val stationRadius = 3.5.dp.toPx() * widthFactor
            fun Offset.screen(): Offset = this * scale + offset

            if (showGrid) drawGrid(scale, offset, palette, textMeasurer)

            val networkAlpha = if (highlight != null) 0.22f else 1f

            // 1) Líneas: primero las futuras (punteadas) para que queden debajo.
            val ordered = lines.sortedBy { if (it.isOperational) 1 else 0 }
            for (line in ordered) {
                if (!line.isOperational && !showFutureLines) continue
                val points = line.stationIds.mapNotNull { stationsById[it]?.worldPosition()?.screen() }
                val future = !line.isOperational
                drawPolyline(
                    points = points,
                    color = Color(line.colorArgb).copy(alpha = if (future) 0.6f * networkAlpha else networkAlpha),
                    width = if (future) lineWidth * 0.7f else lineWidth,
                    dashed = future,
                )
            }

            // 2) Estaciones de la red.
            val viewportRect = Rect(Offset.Zero, size).inflate(40f)
            for (station in stations) {
                if (!station.isOperational && !showFutureLines) continue
                val p = station.worldPosition().screen()
                if (!viewportRect.contains(p)) continue
                val color = station.lines.firstOrNull()?.let { linesById[it] }?.colorArgb?.let(::Color)
                    ?: palette.onBackground.copy(alpha = 0.5f)
                drawStationDot(
                    center = p,
                    radius = if (station.isTransfer) stationRadius * 1.45f else stationRadius,
                    ring = if (station.isTransfer) palette.onBackground else color,
                    fill = palette.background,
                    alpha = if (station.isOperational) networkAlpha else 0.6f * networkAlpha,
                )
            }

            // 3) Ruta resaltada.
            if (highlight != null) {
                for (ride in highlight.rides) {
                    val color = linesById[ride.line]?.colorArgb?.let(::Color) ?: palette.selection
                    val points = ride.stationIds.mapNotNull { stationsById[it]?.worldPosition()?.screen() }
                    drawPolyline(points, color, lineWidth * 1.9f, dashed = false)
                    ride.stationIds.forEach { id ->
                        val p = stationsById[id]?.worldPosition()?.screen() ?: return@forEach
                        if (id in ride.stopIds || ride.stopIds.size == ride.stationIds.size) {
                            drawStationDot(p, stationRadius * 1.3f, color, palette.background, 1f)
                        } else {
                            // Estación que el tren expreso pasa sin detenerse.
                            drawCircle(palette.background, radius = stationRadius * 0.6f, center = p)
                        }
                    }
                }
                highlight.transferStationIds.forEach { id ->
                    stationsById[id]?.worldPosition()?.screen()?.let {
                        drawStationDot(it, stationRadius * 1.9f, palette.onBackground, palette.background, 1f)
                    }
                }
                listOf(highlight.originId, highlight.destinationId).forEach { id ->
                    stationsById[id]?.worldPosition()?.screen()?.let {
                        drawCircle(palette.selection, radius = stationRadius * 2.2f, center = it)
                        drawCircle(palette.background, radius = stationRadius * 1.0f, center = it)
                    }
                }
            }

            // 4) Estación seleccionada.
            selectedStationId?.let { stationsById[it] }?.let { station ->
                val p = station.worldPosition().screen()
                drawCircle(palette.selection, radius = stationRadius * 3f, center = p, style = Stroke(2.5.dp.toPx()))
            }

            // 5) Nombres: con zoom suficiente, o los de la ruta y la seleccionada.
            val labelStyle = TextStyle(fontSize = 11.sp, color = palette.onBackground)
            val emphasis = highlight?.let { h -> h.rides.flatMap { it.stopIds } + h.transferStationIds }.orEmpty().toSet()
            for (station in stations) {
                if (!station.isOperational && !showFutureLines) continue
                val important = station.id == selectedStationId || station.id in emphasis
                val visibleByZoom = zoomOverFit >= LABEL_ZOOM_OVER_FIT && (station.isOperational || zoomOverFit >= LABEL_ZOOM_OVER_FIT * 1.6f)
                if (!important && !visibleByZoom && !(station.isTransfer && zoomOverFit >= LABEL_ZOOM_OVER_FIT / 1.6f)) continue
                val p = station.worldPosition().screen()
                if (!viewportRect.contains(p)) continue
                drawLabel(
                    textMeasurer = textMeasurer,
                    text = station.name,
                    anchor = p + Offset(stationRadius * 2f, 0f),
                    style = if (important) labelStyle.copy(fontWeight = FontWeight.Bold) else labelStyle,
                    background = palette.background,
                )
            }
        }

        if (showZoomControls || onFullscreen != null) {
            Column(
                modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showZoomControls) {
                    val center = Offset(viewport.width / 2f, viewport.height / 2f)
                    FilledTonalIconButton(onClick = { zoomAround(center, 1.6f) }) {
                        Icon(Icons.Filled.Add, contentDescription = "Acercar")
                    }
                    FilledTonalIconButton(onClick = { zoomAround(center, 1 / 1.6f) }) {
                        Icon(Icons.Filled.Remove, contentDescription = "Alejar")
                    }
                    FilledTonalIconButton(onClick = { fitTo(worldBounds) }) {
                        Icon(Icons.Filled.ZoomOutMap, contentDescription = "Ver toda la red")
                    }
                }
                if (onFullscreen != null) {
                    FilledTonalIconButton(onClick = onFullscreen) {
                        Icon(Icons.Filled.Fullscreen, contentDescription = "Ver mapa en pantalla completa")
                    }
                }
            }
        }
    }
}

/**
 * Zoom y arrastre solo con dos o más dedos. Con un dedo no consume nada, así el scroll de la
 * pantalla que contiene el mapa sigue funcionando (y los toques los maneja detectTapGestures).
 */
private suspend fun PointerInputScope.detectTwoFingerTransformGestures(
    onGesture: (centroid: Offset, pan: Offset, zoom: Float) -> Unit,
) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        do {
            val event = awaitPointerEvent()
            if (event.changes.count { it.pressed } >= 2) {
                val zoom = event.calculateZoom()
                val pan = event.calculatePan()
                if (zoom != 1f || pan != Offset.Zero) {
                    onGesture(event.calculateCentroid(useCurrent = true), pan, zoom)
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
        } while (event.changes.any { it.pressed })
    }
}

private data class MapPalette(
    val background: Color,
    val onBackground: Color,
    val gridColor: Color,
    val selection: Color,
)

private fun DrawScope.drawPolyline(points: List<Offset>, color: Color, width: Float, dashed: Boolean) {
    if (points.size < 2) return
    val path = Path().apply {
        moveTo(points.first().x, points.first().y)
        points.drop(1).forEach { lineTo(it.x, it.y) }
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = width,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round,
            pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(width * 2.2f, width * 1.6f)) else null,
        ),
    )
}

private fun DrawScope.drawStationDot(center: Offset, radius: Float, ring: Color, fill: Color, alpha: Float) {
    drawCircle(fill.copy(alpha = max(alpha, 0.35f)), radius = radius, center = center)
    drawCircle(ring.copy(alpha = alpha), radius = radius, center = center, style = Stroke(width = max(radius * 0.45f, 1.5f)))
}

private fun DrawScope.drawLabel(
    textMeasurer: TextMeasurer,
    text: String,
    anchor: Offset,
    style: TextStyle,
    background: Color,
) {
    val layout = textMeasurer.measure(text, style)
    val topLeft = Offset(anchor.x, anchor.y - layout.size.height / 2f)
    drawRect(
        color = background.copy(alpha = 0.75f),
        topLeft = topLeft - Offset(2f, 0f),
        size = Size(layout.size.width + 4f, layout.size.height.toFloat()),
    )
    drawText(layout, topLeft = topLeft)
}

/** Grilla A1–H8 (columnas A–H de oeste a este, filas 1–8 de norte a sur). */
private fun DrawScope.drawGrid(scale: Float, offset: Offset, palette: MapPalette, textMeasurer: TextMeasurer) {
    val n = GridPosition.GRID_SIZE
    val cellW = WORLD_WIDTH / n
    val cellH = WORLD_HEIGHT / n
    val gridColor = palette.gridColor.copy(alpha = 0.18f)
    val labelStyle = TextStyle(fontSize = 10.sp, color = palette.gridColor.copy(alpha = 0.8f))
    fun w(x: Float, y: Float) = Offset(WORLD_PADDING + x, WORLD_PADDING + y) * scale + offset
    for (i in 0..n) {
        drawLine(gridColor, w(i * cellW, 0f), w(i * cellW, WORLD_HEIGHT), strokeWidth = 1f)
        drawLine(gridColor, w(0f, i * cellH), w(WORLD_WIDTH, i * cellH), strokeWidth = 1f)
    }
    for (i in 0 until n) {
        val column = ('A' + i).toString()
        val top = w(i * cellW + cellW / 2, 0f)
        val colLayout = textMeasurer.measure(column, labelStyle)
        drawText(colLayout, topLeft = Offset(top.x - colLayout.size.width / 2f, top.y - colLayout.size.height - 2f))
        val left = w(0f, i * cellH + cellH / 2)
        val rowLayout = textMeasurer.measure((i + 1).toString(), labelStyle)
        drawText(rowLayout, topLeft = Offset(left.x - rowLayout.size.width - 4f, left.y - rowLayout.size.height / 2f))
    }
}
