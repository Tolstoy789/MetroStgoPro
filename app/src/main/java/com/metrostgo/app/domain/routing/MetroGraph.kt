package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.ExpressType
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroLine
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.model.TransferReason

/**
 * Nodo del grafo: estar en el andén de [line] en [stationId], en un tren de [trainRoute].
 *
 * Sin Ruta Expresa (o en líneas sin expresa) [trainRoute] es null. Con expresa activa, una
 * línea con expresa tiene dos "capas": la de trenes [ExpressType.ROJA] y la de [ExpressType.VERDE];
 * cada capa solo tiene nodos en las estaciones donde ese tren se detiene.
 */
data class GraphNode(val stationId: String, val line: LineId, val trainRoute: ExpressType?)

sealed interface GraphEdge {
    val to: GraphNode
    val minutes: Double

    /**
     * Viaje entre dos paradas consecutivas del mismo tren.
     * @property passedStationIds Estaciones recorridas, desde la siguiente a la de salida hasta [to] incluida.
     */
    data class Ride(
        override val to: GraphNode,
        override val minutes: Double,
        val passedStationIds: List<String>,
    ) : GraphEdge

    /** Cambio de línea o de tren expreso dentro de la misma estación. */
    data class Transfer(
        override val to: GraphNode,
        override val minutes: Double,
        val reason: TransferReason,
    ) : GraphEdge
}

/**
 * Grafo ponderado de la red en servicio. Se construye para un conjunto de [RouteOptions] y un
 * estado de Ruta Expresa; con ~130 estaciones la construcción toma menos de un milisegundo.
 */
class MetroGraph private constructor(
    val stationsById: Map<String, Station>,
    val linesById: Map<LineId, MetroLine>,
    val expressActive: Boolean,
    private val adjacency: Map<GraphNode, List<GraphEdge>>,
) {
    val nodes: Set<GraphNode> get() = adjacency.keys

    fun edgesFrom(node: GraphNode): List<GraphEdge> = adjacency[node].orEmpty()

    fun nodesAt(stationId: String): List<GraphNode> = nodesByStation[stationId].orEmpty()

    private val nodesByStation: Map<String, List<GraphNode>> = adjacency.keys.groupBy { it.stationId }

    companion object {
        /** Tipo efectivo de una estación en una línea con expresa: sin clasificación = la atienden todos. */
        fun effectiveExpressType(station: Station, line: LineId): ExpressType =
            station.expressTypeOn(line) ?: ExpressType.COMUN

        fun build(
            lines: List<MetroLine>,
            stations: List<Station>,
            options: RouteOptions,
            expressActive: Boolean,
            timeModel: TravelTimeModel = TravelTimeModel.DEFAULT,
        ): MetroGraph {
            val stationsById = stations.associateBy { it.id }
            val operational = lines.filter { it.isOperational }
            val adjacency = LinkedHashMap<GraphNode, MutableList<GraphEdge>>()
            fun addEdge(from: GraphNode, edge: GraphEdge) {
                adjacency.getOrPut(from) { mutableListOf() }.add(edge)
                adjacency.getOrPut(edge.to) { mutableListOf() }
            }

            for (line in operational) {
                val layers: List<ExpressType?> =
                    if (expressActive && line.hasExpressService) listOf(ExpressType.ROJA, ExpressType.VERDE) else listOf(null)

                for (layer in layers) {
                    val stops = line.stationIds.filter { id ->
                        layer == null || effectiveExpressType(stationsById.getValue(id), line.id).isServedBy(layer)
                    }
                    for ((a, b) in stops.zipWithNext()) {
                        val forward = line.stationsBetween(a, b)
                        val minutes = timeModel.minutesBetweenStops(forward.map { stationsById.getValue(it).geo })
                        val nodeA = GraphNode(a, line.id, layer)
                        val nodeB = GraphNode(b, line.id, layer)
                        addEdge(nodeA, GraphEdge.Ride(nodeB, minutes, forward.drop(1)))
                        addEdge(nodeB, GraphEdge.Ride(nodeA, minutes, forward.asReversed().drop(1)))
                    }
                }

                // Cambio de tren Roja ↔ Verde: solo donde se detienen ambos (estaciones Común).
                if (layers.size == 2) {
                    line.stationIds
                        .filter { effectiveExpressType(stationsById.getValue(it), line.id) == ExpressType.COMUN }
                        .forEach { id ->
                            val roja = GraphNode(id, line.id, ExpressType.ROJA)
                            val verde = GraphNode(id, line.id, ExpressType.VERDE)
                            val penalty = options.expressTrainChangePenaltyMinutes
                            addEdge(roja, GraphEdge.Transfer(verde, penalty, TransferReason.EXPRESS_TRAIN_CHANGE))
                            addEdge(verde, GraphEdge.Transfer(roja, penalty, TransferReason.EXPRESS_TRAIN_CHANGE))
                        }
                }
            }

            // Combinaciones entre líneas dentro de la misma estación.
            adjacency.keys.groupBy { it.stationId }.values.forEach { nodesHere ->
                for (from in nodesHere) for (to in nodesHere) {
                    if (from.line != to.line) {
                        addEdge(from, GraphEdge.Transfer(to, options.transferPenaltyMinutes, TransferReason.LINE_CHANGE))
                    }
                }
            }

            return MetroGraph(
                stationsById = stationsById,
                linesById = operational.associateBy { it.id },
                expressActive = expressActive,
                adjacency = adjacency,
            )
        }
    }
}
