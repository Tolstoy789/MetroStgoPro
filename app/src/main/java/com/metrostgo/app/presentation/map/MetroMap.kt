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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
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
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.metrostgo.app.domain.model.GridPosition
import com.metrostgo.app.domain.model.LineStatus
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.Station
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Tamaño del "mundo" del mapa: la proporción respeta la geografía (~20 km × 27 km). */
private const val WORLD_WIDTH = 1000f
private const val WORLD_HEIGHT = 1350f
private const val WORLD_PADDING = 48f
private const val MAX_ZOOM_OVER_FIT = 12f
private const val LABEL_ZOOM_OVER_FIT = 2.4f

/** Los nombres se reubican solo cuando el zoom cambia más de un 12 %, no en cada cuadro. */
private const val LABEL_ZOOM_STEP = 1.12f


/**
 * Posición en el mundo del mapa de una estación: la esquemática si [schematic] (y la estación la
 * tiene), si no la geográfica. Ambas son [GridPosition] normalizadas.
 */
private fun Station.worldPosition(schematic: Boolean): Offset {
    val position = if (schematic) this.schematic ?: grid else grid
    return Offset(WORLD_PADDING + position.x * WORLD_WIDTH, WORLD_PADDING + position.y * WORLD_HEIGHT)
}

private val worldBounds = Rect(0f, 0f, WORLD_WIDTH + 2 * WORLD_PADDING, WORLD_HEIGHT + 2 * WORLD_PADDING)

/** Cache de textos medidos: alcanza para todos los nombres de estación, distintivos y la grilla. */
private const val LABEL_CACHE_SIZE = 320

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
 * - [highlight] resalta una ruta (con flechas de sentido y combinaciones numeradas) y atenúa el resto.
 * - Combinaciones con arcos del color de cada línea; distintivo de línea en cada terminal.
 * - Líneas con borde (separa los cruces y da contraste en modo oscuro).
 * - Futuras: en construcción con guiones (L7, L9) y en proyecto con puntos (L8).
 * - Nombres con halo, ubicados para no pisarse; primero combinaciones y terminales, el resto al acercar.
 * - [schematic]: diagrama esquemático (tramos a 45°/90°) si todas las estaciones lo traen; si no,
 *   posiciones geográficas. La grilla A1–H8 (opcional) solo se dibuja en la vista geográfica.
 */
@Composable
fun MetroMap(
    lines: List<MetroLine>,
    stations: List<Station>,
    modifier: Modifier = Modifier,
    highlight: MapRouteHighlight? = null,
    selectedStationId: String? = null,
    showFutureLines: Boolean = true,
    schematic: Boolean = true,
    showGrid: Boolean = false,
    showZoomControls: Boolean = true,
    gestures: MapGestures = MapGestures.FULL,
    onFullscreen: (() -> Unit)? = null,
    onStationClick: (Station) -> Unit = {},
) {
    val linesById = remember(lines) { lines.associateBy { it.id } }
    val textMeasurer = rememberTextMeasurer(cacheSize = LABEL_CACHE_SIZE)
    val density = LocalDensity.current
    val colors = MaterialTheme.colorScheme

    // Todo lo que no depende del zoom ni del arrastre se calcula una vez, no en cada cuadro del gesto.
    // Un paquete de datos con estaciones sin posición esquemática cae entero a la vista geográfica,
    // para no mezclar ambas.
    val useSchematic = remember(stations, schematic) { schematic && stations.all { it.schematic != null } }
    val worldById = remember(stations, useSchematic) { stations.associate { it.id to it.worldPosition(useSchematic) } }
    val visibleStations = remember(stations, showFutureLines) {
        stations.filter { it.isOperational || showFutureLines }
    }
    val terminalIds = remember(lines) {
        lines.filter { it.isOperational }.flatMap { listOf(it.terminalA, it.terminalB) }.toSet()
    }
    val dots = remember(visibleStations, linesById, terminalIds, worldById) {
        visibleStations.map { station ->
            StationDot(
                station = station,
                world = worldById.getValue(station.id),
                lineColors = station.lines.sortedBy { it.ordinal }.mapNotNull { linesById[it]?.colorArgb?.let(::Color) },
                plannedColor = station.plannedLines.firstOrNull()?.let { linesById[it] }?.colorArgb?.let(::Color),
                isTerminal = station.id in terminalIds,
            )
        }
    }
    // Trazados en coordenadas del mundo: se dibujan con una transformación, sin rearmarlos al mover el mapa.
    val linePaths = remember(lines, worldById, showFutureLines) {
        lines.filter { it.isOperational || showFutureLines }
            .sortedBy { if (it.isOperational) 1 else 0 } // futuras primero, para que queden debajo
            .mapNotNull { line ->
                worldPath(line.stationIds.mapNotNull(worldById::get))
                    ?.let { LinePath(it, Color(line.colorArgb), line.status) }
            }
    }
    val badges = remember(lines, worldById, showFutureLines) {
        lines.filter { it.isOperational || showFutureLines }.flatMap { line -> terminalBadges(line, worldById) }
    }
    val highlightPaths = remember(highlight, worldById, linesById) {
        highlight?.rides.orEmpty().map { ride ->
            HighlightPath(
                ride = ride,
                path = worldPath(ride.stationIds.mapNotNull(worldById::get)),
                color = linesById[ride.line]?.colorArgb?.let(::Color),
            )
        }
    }
    val emphasis = remember(highlight) {
        highlight?.let { h -> h.rides.flatMap { it.stopIds } + h.transferStationIds }.orEmpty().toSet()
    }
    val labelStyle = remember(colors.onSurface) {
        TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = colors.onSurface)
    }
    val transferLabelStyle = remember(labelStyle) { labelStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    // Halo: el mismo texto con trazo grueso del color del fondo, dibujado debajo. Va en su propio
    // estilo porque el color que se pasa a drawText no reemplaza al del estilo en el trazo.
    val haloStroke = remember(density) { Stroke(width = with(density) { 2.5.dp.toPx() }, join = StrokeJoin.Round) }
    val labelHaloStyle = remember(labelStyle, colors.surface, haloStroke) {
        labelStyle.copy(color = colors.surface, drawStyle = haloStroke)
    }
    val transferHaloStyle = remember(transferLabelStyle, colors.surface, haloStroke) {
        transferLabelStyle.copy(color = colors.surface, drawStyle = haloStroke)
    }
    val labelCache = remember { LabelCache() }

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
    LaunchedEffect(viewport, highlight, worldById) {
        if (viewport == IntSize.Zero) return@LaunchedEffect
        val ids = highlight?.allStationIds.orEmpty()
        if (ids.isEmpty()) {
            fitTo(worldBounds)
        } else {
            val points = ids.mapNotNull(worldById::get)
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
                .clipToBounds()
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
                .pointerInput(dots) {
                    detectTapGestures(
                        onDoubleTap = { zoomAround(it, 2f) },
                        onTap = { tap ->
                            // Se compara en el mundo: una sola conversión del toque en vez de una por estación.
                            val worldTap = (tap - offset) / scale
                            val nearest = dots.minByOrNull { (it.world - worldTap).getDistanceSquared() }
                            if (nearest != null && (nearest.world - worldTap).getDistance() * scale <= hitRadiusPx) {
                                onStationClick(nearest.station)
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
                isDark = colors.surface.luminance() < 0.5f,
            )
            drawRect(palette.background)
            val zoomOverFit = scale / baseFitScale
            val metrics = MapMetrics.at(zoomOverFit, density = this)
            val lineWidth = metrics.lineWidth
            val stationRadius = metrics.stationRadius
            fun Offset.screen(): Offset = this * scale + offset

            if (showGrid && !useSchematic) drawGrid(scale, offset, palette, textMeasurer)

            val networkAlpha = if (highlight != null) 0.22f else 1f

            // 1) Líneas: las futuras (debajo) y luego las en servicio, cada una sobre un borde que
            //    las separa en los cruces y les da contraste en modo oscuro.
            for (line in linePaths) {
                drawLinePath(line, lineWidth, palette, networkAlpha, scale, offset)
            }

            // 2) Estaciones de la red.
            val viewportRect = Rect(Offset.Zero, size).inflate(60f)
            for (dot in dots) {
                val p = dot.world.screen()
                if (!viewportRect.contains(p)) continue
                drawNetworkStation(dot, p, stationRadius, palette, networkAlpha)
            }

            // 3) Distintivos de línea en las terminales.
            for (badge in badges) {
                val p = badge.world.screen()
                if (!viewportRect.inflate(80f).contains(p)) continue
                drawTerminalBadge(badge, p, stationRadius, textMeasurer, palette, networkAlpha)
            }

            // 4) Ruta resaltada.
            if (highlight != null) {
                for ((ride, path, rideColor) in highlightPaths) {
                    val color = rideColor ?: palette.selection
                    path?.let {
                        drawWorldPath(it, palette.background, lineWidth * 1.9f + 4.dp.toPx(), PathStyle.SOLID, scale, offset)
                        drawWorldPath(it, color, lineWidth * 1.9f, PathStyle.SOLID, scale, offset)
                    }
                    val points = ride.stationIds.mapNotNull { worldById[it]?.screen() }
                    drawDirectionArrows(points, lineWidth * 1.9f, palette.background)
                    ride.stationIds.forEach { id ->
                        val p = worldById[id]?.screen() ?: return@forEach
                        if (id in ride.stopIds || ride.stopIds.size == ride.stationIds.size) {
                            drawStationDot(p, stationRadius * 1.3f, color, palette.background, 1f)
                        } else {
                            // Estación que el tren expreso pasa sin detenerse.
                            drawCircle(palette.background, radius = stationRadius * 0.6f, center = p)
                        }
                    }
                }
                highlight.transferStationIds.forEachIndexed { index, id ->
                    val p = worldById[id]?.screen() ?: return@forEachIndexed
                    drawStationDot(p, stationRadius * 1.9f, palette.onBackground, palette.background, 1f)
                    drawTransferNumber(index + 1, p + Offset(stationRadius * 2.4f, -stationRadius * 2.4f), stationRadius, textMeasurer, palette)
                }
                listOf(highlight.originId, highlight.destinationId).forEach { id ->
                    worldById[id]?.screen()?.let {
                        drawCircle(palette.selection, radius = stationRadius * 2.2f, center = it)
                        drawCircle(palette.background, radius = stationRadius * 1.0f, center = it)
                    }
                }
            }

            // 5) Estación seleccionada.
            selectedStationId?.let { worldById[it] }?.let { world ->
                val p = world.screen()
                drawCircle(palette.selection, radius = stationRadius * 3f, center = p, style = Stroke(2.5.dp.toPx()))
            }

            // 6) Nombres con halo. La ubicación se recalcula solo al cambiar de escalón de zoom.
            val labels = labelCache.placementFor(
                scale = scale,
                baseFitScale = baseFitScale,
                dots = dots,
                badges = badges,
                emphasis = emphasis,
                selectedStationId = selectedStationId,
                measure = { station, bold -> textMeasurer.measure(station.name, if (bold) transferLabelStyle else labelStyle) },
                measureHalo = { station, bold -> textMeasurer.measure(station.name, if (bold) transferHaloStyle else labelHaloStyle) },
                styleKey = labelHaloStyle,
                density = this,
            )
            for (label in labels) {
                val p = label.dot.world.screen()
                if (!viewportRect.contains(p)) continue
                val gap = labelGap(label.dot, stationRadius, this)
                val box = MapLabelPlacer.boxFor(
                    LabelRequest(label.dot.station.id, p.x, p.y, gap, label.layout.size.width.toFloat(), label.layout.size.height.toFloat()),
                    label.side,
                )
                val topLeft = Offset(box.left, box.top)
                drawText(label.halo, topLeft = topLeft)
                drawText(label.layout, topLeft = topLeft)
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
    val isDark: Boolean,
)

/** Grosor de línea y radio de estación (en píxeles) para un zoom: crecen con el zoom, pero menos que él. */
private class MapMetrics(val lineWidth: Float, val stationRadius: Float) {
    companion object {
        fun at(zoomOverFit: Float, density: Density): MapMetrics {
            val factor = sqrt(zoomOverFit).coerceIn(1f, 3f)
            return with(density) { MapMetrics(lineWidth = 5.dp.toPx() * factor, stationRadius = 3.5.dp.toPx() * factor) }
        }
    }
}

/** Proporciones del marcador de combinación, en múltiplos del radio de estación. */
private const val TRANSFER_INNER = 1.55f
private const val TRANSFER_ARC_RADIUS = 2.2f
private const val TRANSFER_ARC_WIDTH = 0.5f
private const val TRANSFER_ARC_GAP_DEGREES = 18f

/**
 * Estación ya ubicada en el mundo del mapa.
 *
 * @property lineColors colores de sus líneas en servicio, en orden de línea.
 * @property plannedColor color de su primera línea futura (para estaciones que aún no operan).
 */
private class StationDot(
    val station: Station,
    val world: Offset,
    val lineColors: List<Color>,
    val plannedColor: Color?,
    val isTerminal: Boolean,
) {
    val isTransfer: Boolean get() = lineColors.size > 1
}

/** Radio visible de la estación dibujada, en píxeles: lo que un nombre no debe tapar. */
private fun StationDot.visualRadius(stationRadius: Float): Float = when {
    isTransfer -> stationRadius * (TRANSFER_ARC_RADIUS + TRANSFER_ARC_WIDTH / 2)
    station.isOperational -> stationRadius * if (isTerminal) 1.6f else 1.3f
    else -> stationRadius
}

/** Distancia entre el centro de la estación y su nombre. */
private fun labelGap(dot: StationDot, stationRadius: Float, density: Density): Float =
    dot.visualRadius(stationRadius) + with(density) { 3.dp.toPx() }

/** Trazado de una línea en coordenadas del mundo. */
private class LinePath(val path: Path, val color: Color, val status: LineStatus)

/** Distintivo de línea (L1, L2… o "L7 · 2028") junto a una terminal; [direction] apunta hacia afuera. */
private class TerminalBadge(
    val world: Offset,
    val direction: Offset,
    val text: String,
    val color: Color,
    val future: Boolean,
)

private fun terminalBadges(line: MetroLine, worldById: Map<String, Offset>): List<TerminalBadge> {
    val year = line.expectedOpening?.let { Regex("\\d{4}").find(it)?.value }
    val text = if (line.isOperational || year == null) line.id.code else "${line.id.code} · $year"
    val ids = line.stationIds
    return listOf(ids.first() to ids[1], ids.last() to ids[ids.size - 2]).mapNotNull { (end, neighbor) ->
        val p = worldById[end] ?: return@mapNotNull null
        val q = worldById[neighbor] ?: return@mapNotNull null
        val d = p - q
        val length = d.getDistance()
        val direction = if (length > 0f) d / length else Offset(1f, 0f)
        TerminalBadge(p, direction, text, Color(line.colorArgb), future = !line.isOperational)
    }
}

/** Tamaño de la píldora de un distintivo, en píxeles (estimado por largo del texto, sin medirlo). */
private fun badgeSize(text: String, density: Density): Size = with(density) {
    Size(width = 6.5.dp.toPx() * text.length + 10.dp.toPx(), height = 16.dp.toPx())
}

/** Centro de la píldora: separada de la terminal hacia afuera de la línea. */
private fun badgeCenter(station: Offset, badge: TerminalBadge, stationRadius: Float, density: Density): Offset {
    val size = badgeSize(badge.text, density)
    val reach = stationRadius * 1.6f + with(density) { 6.dp.toPx() } +
        abs(badge.direction.x) * size.width / 2 + abs(badge.direction.y) * size.height / 2
    return station + badge.direction * reach
}

/** Tramo de la ruta resaltada; [path] es null si el tramo tiene menos de dos estaciones ubicadas. */
private data class HighlightPath(val ride: HighlightedRide, val path: Path?, val color: Color?)

/** Nombre ya ubicado: el lado se elige una vez por escalón de zoom. */
private class PlacedLabel(val dot: StationDot, val layout: TextLayoutResult, val halo: TextLayoutResult, val side: LabelSide)

/**
 * Guarda la ubicación de los nombres y solo la recalcula cuando cambia el escalón de zoom, la
 * ruta, la selección o la red. Así el arrastre no reubica nombres en cada cuadro.
 */
private class LabelCache {
    private var key: List<Any?>? = null
    private var placed: List<PlacedLabel> = emptyList()

    fun placementFor(
        scale: Float,
        baseFitScale: Float,
        dots: List<StationDot>,
        badges: List<TerminalBadge>,
        emphasis: Set<String>,
        selectedStationId: String?,
        measure: (Station, Boolean) -> TextLayoutResult,
        measureHalo: (Station, Boolean) -> TextLayoutResult,
        styleKey: Any,
        density: Density,
    ): List<PlacedLabel> {
        val step = (ln(scale / baseFitScale) / ln(LABEL_ZOOM_STEP)).roundToInt()
        val newKey = listOf(step, baseFitScale, dots, badges, emphasis, selectedStationId, density.density, density.fontScale, styleKey)
        if (newKey == key) return placed

        val zoom = LABEL_ZOOM_STEP.pow(step)
        val stepScale = baseFitScale * zoom
        val radius = MapMetrics.at(zoom, density).stationRadius

        fun isImportant(dot: StationDot) = dot.station.id == selectedStationId || dot.station.id in emphasis
        fun priority(dot: StationDot): Int = when {
            isImportant(dot) -> 0
            dot.isTransfer -> 1
            dot.isTerminal -> 2
            dot.station.isOperational -> 3
            else -> 4
        }
        fun isEligible(dot: StationDot): Boolean = when (priority(dot)) {
            0 -> true
            1, 2 -> zoom >= LABEL_ZOOM_OVER_FIT / 2.4f
            3 -> zoom >= LABEL_ZOOM_OVER_FIT / 1.4f
            else -> zoom >= LABEL_ZOOM_OVER_FIT * 1.3f
        }

        val candidates = dots.filter(::isEligible).sortedBy(::priority)
        val layouts = candidates.associateWith { dot -> measure(dot.station, priority(dot) <= 1) }
        val requests = candidates.map { dot ->
            val p = dot.world * stepScale
            val layout = layouts.getValue(dot)
            LabelRequest(
                key = dot.station.id,
                x = p.x,
                y = p.y,
                gap = labelGap(dot, radius, density),
                width = layout.size.width.toFloat(),
                height = layout.size.height.toFloat(),
                forced = isImportant(dot),
            )
        }
        val obstacles = dots.map { dot ->
            val p = dot.world * stepScale
            val r = dot.visualRadius(radius)
            LabelBox(p.x - r, p.y - r, p.x + r, p.y + r)
        } + badges.map { badge ->
            val c = badgeCenter(badge.world * stepScale, badge, radius, density)
            val s = badgeSize(badge.text, density)
            LabelBox(c.x - s.width / 2, c.y - s.height / 2, c.x + s.width / 2, c.y + s.height / 2)
        }
        val sides = MapLabelPlacer.place(requests, obstacles)
        placed = candidates.mapNotNull { dot ->
            sides[dot.station.id]?.let { PlacedLabel(dot, layouts.getValue(dot), measureHalo(dot.station, priority(dot) <= 1), it) }
        }
        key = newKey
        return placed
    }
}

/** Polilínea en coordenadas del mundo, o null si no alcanza a ser un trazo. */
private fun worldPath(points: List<Offset>): Path? {
    if (points.size < 2) return null
    return Path().apply {
        moveTo(points.first().x, points.first().y)
        for (i in 1 until points.size) lineTo(points[i].x, points[i].y)
    }
}

private enum class PathStyle { SOLID, DASHED, DOTTED }

/**
 * Dibuja un trazado del mundo con la transformación de la vista. [width] está en píxeles de
 * pantalla: se divide por [zoom] porque el lienzo escala también el grosor y el punteado. Es
 * dibujo vectorial, así que sigue nítido con cualquier zoom.
 */
private fun DrawScope.drawWorldPath(path: Path, color: Color, width: Float, style: PathStyle, zoom: Float, offset: Offset) {
    val worldWidth = width / zoom
    withTransform({
        translate(offset.x, offset.y)
        scale(zoom, zoom, pivot = Offset.Zero)
    }) {
        drawPath(
            path = path,
            color = color,
            style = Stroke(
                width = worldWidth,
                cap = if (style == PathStyle.DASHED) StrokeCap.Butt else StrokeCap.Round,
                join = StrokeJoin.Round,
                pathEffect = when (style) {
                    PathStyle.SOLID -> null
                    PathStyle.DASHED -> PathEffect.dashPathEffect(floatArrayOf(worldWidth * 2.4f, worldWidth * 1.4f))
                    // Trazos de largo casi cero con punta redonda: una fila de puntos.
                    PathStyle.DOTTED -> PathEffect.dashPathEffect(floatArrayOf(worldWidth * 0.01f, worldWidth * 1.9f))
                },
            ),
        )
    }
}

/**
 * Línea con su borde: del color del fondo en modo claro (separa los cruces) y claro y
 * translúcido en modo oscuro (L3, L4 y L6 no se pierden sobre el fondo).
 */
private fun DrawScope.drawLinePath(
    line: LinePath,
    lineWidth: Float,
    palette: MapPalette,
    alpha: Float,
    zoom: Float,
    offset: Offset,
) {
    val casing = 3.dp.toPx()
    if (line.status == LineStatus.OPERATIONAL) {
        val casingColor = if (palette.isDark) Color.White.copy(alpha = 0.32f * alpha) else palette.background
        drawWorldPath(line.path, casingColor, lineWidth + casing, PathStyle.SOLID, zoom, offset)
        drawWorldPath(line.path, line.color.copy(alpha = alpha), lineWidth, PathStyle.SOLID, zoom, offset)
    } else {
        val width = lineWidth * 0.75f
        drawWorldPath(line.path, palette.background.copy(alpha = alpha), width + casing, PathStyle.SOLID, zoom, offset)
        val style = if (line.status == LineStatus.PLANNED) PathStyle.DOTTED else PathStyle.DASHED
        drawWorldPath(line.path, line.color.copy(alpha = 0.85f * alpha), width, style, zoom, offset)
    }
}

private fun DrawScope.drawStationDot(center: Offset, radius: Float, ring: Color, fill: Color, alpha: Float) {
    drawCircle(fill.copy(alpha = max(alpha, 0.35f)), radius = radius, center = center)
    drawCircle(ring.copy(alpha = alpha), radius = radius, center = center, style = Stroke(width = max(radius * 0.45f, 1.5f)))
}

/** Estación de la red: simple, terminal, combinación (con arcos de cada línea) o futura. */
private fun DrawScope.drawNetworkStation(dot: StationDot, center: Offset, stationRadius: Float, palette: MapPalette, alpha: Float) {
    when {
        !dot.station.isOperational -> {
            val color = dot.plannedColor ?: palette.onBackground
            drawCircle(palette.background.copy(alpha = alpha), radius = stationRadius * 0.8f, center = center)
            drawCircle(
                color.copy(alpha = 0.75f * alpha),
                radius = stationRadius * 0.8f,
                center = center,
                style = Stroke(width = stationRadius * 0.45f),
            )
        }
        dot.isTransfer -> {
            val inner = stationRadius * TRANSFER_INNER
            drawCircle(palette.background.copy(alpha = max(alpha, 0.35f)), radius = inner, center = center)
            drawCircle(palette.onBackground.copy(alpha = alpha), radius = inner, center = center, style = Stroke(width = inner * 0.36f))
            val arcRadius = stationRadius * TRANSFER_ARC_RADIUS
            val n = dot.lineColors.size
            val sweep = 360f / n - TRANSFER_ARC_GAP_DEGREES
            dot.lineColors.forEachIndexed { i, color ->
                drawArc(
                    color = color.copy(alpha = alpha),
                    startAngle = -90f + 360f * i / n + TRANSFER_ARC_GAP_DEGREES / 2,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = center - Offset(arcRadius, arcRadius),
                    size = Size(arcRadius * 2, arcRadius * 2),
                    style = Stroke(width = stationRadius * TRANSFER_ARC_WIDTH, cap = StrokeCap.Round),
                )
            }
        }
        else -> {
            val color = dot.lineColors.firstOrNull() ?: palette.onBackground
            drawStationDot(center, stationRadius * if (dot.isTerminal) 1.35f else 1.05f, color, palette.background, alpha)
        }
    }
}

/** Píldora con el código de la línea junto a su terminal (rellena si opera; con borde si es futura). */
private fun DrawScope.drawTerminalBadge(
    badge: TerminalBadge,
    station: Offset,
    stationRadius: Float,
    textMeasurer: TextMeasurer,
    palette: MapPalette,
    alpha: Float,
) {
    val size = badgeSize(badge.text, this)
    val center = badgeCenter(station, badge, stationRadius, this)
    val topLeft = center - Offset(size.width / 2, size.height / 2)
    val corner = CornerRadius(size.height / 2, size.height / 2)
    val badgeAlpha = if (badge.future) 0.9f * alpha else alpha
    drawLine(
        badge.color.copy(alpha = badgeAlpha),
        start = station,
        end = center,
        strokeWidth = if (badge.future) 1.5.dp.toPx() else 2.dp.toPx(),
    )
    val textColor = if (badge.future) {
        drawRoundRect(palette.background.copy(alpha = max(alpha, 0.35f)), topLeft, size, corner)
        drawRoundRect(badge.color.copy(alpha = badgeAlpha), topLeft, size, corner, style = Stroke(1.5.dp.toPx()))
        palette.onBackground
    } else {
        drawRoundRect(badge.color.copy(alpha = badgeAlpha), topLeft, size, corner)
        if (badge.color.luminance() > 0.45f) Color(0xFF231918) else Color.White
    }
    val layout = textMeasurer.measure(badge.text, TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = textColor))
    drawText(
        layout,
        topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f),
        alpha = badgeAlpha,
    )
}

/** Chevrones blancos a mitad de cada tramo, apuntando hacia el destino. */
private fun DrawScope.drawDirectionArrows(points: List<Offset>, width: Float, color: Color) {
    val half = width * 0.34f
    for (i in 0 until points.size - 1) {
        val a = points[i]
        val b = points[i + 1]
        val d = b - a
        val length = d.getDistance()
        if (length < width * 4f) continue
        val u = d / length
        val n = Offset(-u.y, u.x)
        val mid = (a + b) / 2f
        val tip = mid + u * (half * 0.6f)
        val back = mid - u * (half * 0.6f)
        val stroke = max(width * 0.2f, 1.5f)
        drawLine(color, back + n * half, tip, strokeWidth = stroke, cap = StrokeCap.Round)
        drawLine(color, back - n * half, tip, strokeWidth = stroke, cap = StrokeCap.Round)
    }
}

/** Número de la combinación (1, 2…) en orden de viaje. */
private fun DrawScope.drawTransferNumber(
    number: Int,
    center: Offset,
    stationRadius: Float,
    textMeasurer: TextMeasurer,
    palette: MapPalette,
) {
    val radius = max(stationRadius * 1.5f, 8.dp.toPx())
    drawCircle(palette.background, radius = radius + 1.5.dp.toPx(), center = center)
    drawCircle(palette.onBackground, radius = radius, center = center)
    val layout = textMeasurer.measure(
        number.toString(),
        TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, color = palette.background),
    )
    drawText(layout, topLeft = center - Offset(layout.size.width / 2f, layout.size.height / 2f))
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
