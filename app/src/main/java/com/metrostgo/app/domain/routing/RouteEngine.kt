package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import com.metrostgo.app.domain.model.TransferReason
import java.time.LocalDateTime
import java.util.PriorityQueue

/**
 * Motor de rutas A* sobre [MetroGraph]. Minimiza el costo de cada tramo ([GraphEdge.cost]: tiempo
 * más las preferencias) contando la espera inicial en el andén. La heurística es la distancia en
 * línea recta a [TravelTimeModel.HEURISTIC_SPEED_KMH] (nunca sobreestima), así que el resultado es
 * el mismo que Dijkstra pero explorando menos nodos. Con `useHeuristic = false` es Dijkstra puro.
 *
 * Al final ajusta las esperas al tren que realmente sirve: si cualquier tren sirve (entre
 * estaciones Comunes) se espera medio intervalo; si hay que tomar uno Rojo o Verde, uno entero.
 */
class RouteEngine(
    private val useHeuristic: Boolean = true,
) {

    fun findRoute(
        graph: MetroGraph,
        originId: String,
        destinationId: String,
        calculatedAt: LocalDateTime,
    ): RouteSearchResult {
        val origin = graph.stationsById[originId]
        val destination = graph.stationsById[destinationId]
        if (origin == null || !origin.isOperational) return RouteSearchResult.StationNotOperational(originId)
        if (destination == null || !destination.isOperational) return RouteSearchResult.StationNotOperational(destinationId)
        if (originId == destinationId) return RouteSearchResult.SameStation

        val startNodes = graph.nodesAt(originId)
        if (startNodes.isEmpty()) return RouteSearchResult.NoPath

        val heuristic: (GraphNode) -> Double = if (useHeuristic) {
            { node -> TravelTimeModel.lowerBoundMinutes(graph.stationsById.getValue(node.stationId).geo, destination.geo) }
        } else {
            { 0.0 }
        }

        val best = HashMap<GraphNode, Double>()
        val cameFrom = HashMap<GraphNode, Pair<GraphNode, GraphEdge>>()
        val queue = PriorityQueue<QueueEntry>(compareBy { it.priority })
        startNodes.forEach { node ->
            val wait = graph.costs.waitMinutes(node.line, node.trainRoute)
            best[node] = wait
            queue.add(QueueEntry(node, wait, wait + heuristic(node)))
        }

        var reached: GraphNode? = null
        while (queue.isNotEmpty()) {
            val (node, cost, _) = queue.poll() ?: break
            if (cost > (best[node] ?: Double.MAX_VALUE)) continue
            if (node.stationId == destinationId) {
                reached = node
                break
            }
            for (edge in graph.edgesFrom(node)) {
                val candidate = cost + edge.cost
                if (candidate < (best[edge.to] ?: Double.MAX_VALUE)) {
                    best[edge.to] = candidate
                    cameFrom[edge.to] = node to edge
                    queue.add(QueueEntry(edge.to, candidate, candidate + heuristic(edge.to)))
                }
            }
        }
        val end = reached ?: return RouteSearchResult.NoPath

        val steps = ArrayDeque<Pair<GraphNode, GraphEdge>>()
        var cursor = end
        while (true) {
            val step = cameFrom[cursor] ?: break
            steps.addFirst(step)
            cursor = step.first
        }

        val segments = withWaits(graph, buildSegments(graph, steps))
        val firstRide = segments.firstNotNullOf { it as? RouteSegment.Ride }
        val headway = graph.costs.headwayMinutes(firstRide.line)
        return RouteSearchResult.Found(
            RouteResult(
                originId = originId,
                destinationId = destinationId,
                segments = segments,
                expressActive = graph.expressActive,
                calculatedAt = calculatedAt,
                initialWaitMinutes = graph.costs.waitMinutes(firstRide.line, firstRide.trainRoute),
                originHeadwayMinutes = if (firstRide.trainRoute.needsSpecificTrain()) headway * 2 else headway,
            ),
        )
    }

    /** Separa caminata y espera en cada combinación, con la espera del tren que realmente sirve. */
    private fun withWaits(graph: MetroGraph, segments: List<RouteSegment>): List<RouteSegment> =
        segments.mapIndexed { index, segment ->
            if (segment !is RouteSegment.Transfer) return@mapIndexed segment
            when (segment.reason) {
                TransferReason.LINE_CHANGE -> {
                    val next = segments.subList(index + 1, segments.size).firstNotNullOfOrNull { it as? RouteSegment.Ride }
                    val walk = graph.costs.walkMinutes(segment.stationId, segment.fromLine, segment.toLine)
                    val wait = graph.costs.waitMinutes(segment.toLine, next?.trainRoute ?: segment.toTrainRoute)
                    segment.copy(durationMinutes = walk + wait, walkMinutes = walk, waitMinutes = wait)
                }
                TransferReason.EXPRESS_TRAIN_CHANGE -> segment.copy(walkMinutes = 0.0, waitMinutes = segment.durationMinutes)
            }
        }

    private fun ExpressType?.needsSpecificTrain(): Boolean = this == ExpressType.ROJA || this == ExpressType.VERDE

    private fun buildSegments(graph: MetroGraph, steps: List<Pair<GraphNode, GraphEdge>>): List<RouteSegment> {
        val segments = mutableListOf<RouteSegment>()
        var rideStart: GraphNode? = null
        val passed = mutableListOf<String>()
        val stops = mutableListOf<String>()
        var rideMinutes = 0.0

        fun closeRide(endNode: GraphNode) {
            val start = rideStart ?: return
            segments += makeRide(graph, start, endNode, listOf(start.stationId) + passed, listOf(start.stationId) + stops, rideMinutes)
            rideStart = null
            passed.clear()
            stops.clear()
            rideMinutes = 0.0
        }

        var current: GraphNode? = null
        for ((from, edge) in steps) {
            when (edge) {
                is GraphEdge.Ride -> {
                    if (rideStart == null) rideStart = from
                    passed += edge.passedStationIds
                    stops += edge.to.stationId
                    rideMinutes += edge.minutes
                }
                is GraphEdge.Transfer -> {
                    closeRide(from)
                    segments += RouteSegment.Transfer(
                        stationId = from.stationId,
                        fromLine = from.line,
                        toLine = edge.to.line,
                        reason = edge.reason,
                        durationMinutes = edge.minutes,
                        fromTrainRoute = from.trainRoute,
                        toTrainRoute = edge.to.trainRoute,
                    )
                }
            }
            current = edge.to
        }
        current?.let { closeRide(it) }
        return segments
    }

    private fun makeRide(
        graph: MetroGraph,
        start: GraphNode,
        end: GraphNode,
        stationIds: List<String>,
        stopIds: List<String>,
        minutes: Double,
    ): RouteSegment.Ride {
        val line = graph.linesById.getValue(start.line)
        val layer = start.trainRoute
        val trainRoute: ExpressType?
        val effectiveStops: List<String>
        if (layer == null) {
            trainRoute = null
            effectiveStops = stopIds
        } else {
            val startType = MetroGraph.effectiveExpressType(graph.stationsById.getValue(start.stationId), line.id)
            val endType = MetroGraph.effectiveExpressType(graph.stationsById.getValue(end.stationId), line.id)
            if (startType == ExpressType.COMUN && endType == ExpressType.COMUN) {
                // Sirve cualquier tren: se informan solo las paradas que hacen ambos.
                trainRoute = ExpressType.COMUN
                effectiveStops = stationIds.filter {
                    MetroGraph.effectiveExpressType(graph.stationsById.getValue(it), line.id) == ExpressType.COMUN
                }
            } else {
                trainRoute = layer
                effectiveStops = stopIds
            }
        }
        return RouteSegment.Ride(
            line = line.id,
            fromStationId = start.stationId,
            toStationId = end.stationId,
            stationIds = stationIds,
            stopIds = effectiveStops,
            directionTerminalId = line.directionTerminal(start.stationId, end.stationId),
            durationMinutes = minutes,
            trainRoute = trainRoute,
        )
    }

    private data class QueueEntry(val node: GraphNode, val cost: Double, val priority: Double)
}
