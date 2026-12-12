package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.model.RouteSegment
import java.time.LocalDateTime
import java.util.PriorityQueue

/**
 * Motor de rutas A* sobre [MetroGraph]. La heurística es la distancia en línea recta dividida
 * por la velocidad crucero (nunca sobreestima), así que el resultado es el mismo que Dijkstra
 * pero explorando menos nodos. Con `useHeuristic = false` se comporta como Dijkstra puro.
 */
class RouteEngine(
    private val timeModel: TravelTimeModel = TravelTimeModel.DEFAULT,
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
            { node -> timeModel.lowerBoundMinutes(graph.stationsById.getValue(node.stationId).geo, destination.geo) }
        } else {
            { 0.0 }
        }

        val best = HashMap<GraphNode, Double>()
        val cameFrom = HashMap<GraphNode, Pair<GraphNode, GraphEdge>>()
        val queue = PriorityQueue<QueueEntry>(compareBy { it.priority })
        startNodes.forEach { node ->
            best[node] = 0.0
            queue.add(QueueEntry(node, 0.0, heuristic(node)))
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
                val candidate = cost + edge.minutes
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

        val segments = buildSegments(graph, steps)
        return RouteSearchResult.Found(
            RouteResult(
                originId = originId,
                destinationId = destinationId,
                segments = segments,
                expressActive = graph.expressActive,
                calculatedAt = calculatedAt,
            ),
        )
    }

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
