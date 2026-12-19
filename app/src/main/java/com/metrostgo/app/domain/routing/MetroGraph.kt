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

    /** Minutos estimados del tramo: lo que se informa en la ruta. */
    val minutes: Double

    /** Costo para elegir la ruta: [minutes] más la preferencia del usuario (por ejemplo, evitar combinaciones). */
    val cost: Double get() = minutes

    /**
     * Viaje entre dos paradas consecutivas del mismo tren.
     * @property passedStationIds Estaciones recorridas, desde la siguiente a la de salida hasta [to] incluida.
     */
    data class Ride(
        override val to: GraphNode,
        override val minutes: Double,
        val passedStationIds: List<String>,
    ) : GraphEdge

    /**
     * Cambio de línea o de tren expreso dentro de la misma estación.
     * @property minutes Caminata más espera del próximo tren.
     * @property penalty Minutos extra que solo pesan al elegir la ruta.
     */
    data class Transfer(
        override val to: GraphNode,
        override val minutes: Double,
        val reason: TransferReason,
        val penalty: Double = 0.0,
    ) : GraphEdge {
        override val cost: Double get() = minutes + penalty
    }
}

/**
 * Grafo ponderado de la red en servicio. Se construye para un conjunto de [RouteOptions], un
 * estado de Ruta Expresa y los [costs] de la hora de salida (tiempos del horario oficial,
 * caminatas y frecuencias); con ~130 estaciones la construcción toma menos de un milisegundo.
 */
class MetroGraph private constructor(
    val stationsById: Map<String, Station>,
    val linesById: Map<LineId, MetroLine>,
    val expressActive: Boolean,
    val costs: NetworkCosts,
    private val adjacency: Map<GraphNode, List<GraphEdge>>,
) {
    val nodes: Set<GraphNode> get() = adjacency.keys

    fun edgesFrom(node: GraphNode): List<GraphEdge> = adjacency[node].orEmpty()

    fun nodesAt(stationId: String): List<GraphNode> = nodesByStation[stationId].orEmpty()

    private val nodesByStation: Map<String, List<GraphNode>> = adjacency.keys.groupBy { it.stationId }

    companion object {
        /**
         * Minutos extra para combinar en una estación de `avoidTransferAt`: tantos que el motor busca
         * otra combinación, pero sin prohibirla (si no hay otra, la ruta igual sale).
         */
        const val AVOID_TRANSFER_PENALTY = 60.0

        /** Tipo efectivo de una estación en una línea con expresa: sin clasificación = la atienden todos. */
        fun effectiveExpressType(station: Station, line: LineId): ExpressType =
            station.expressTypeOn(line) ?: ExpressType.COMUN

        fun build(
            lines: List<MetroLine>,
            stations: List<Station>,
            options: RouteOptions,
            expressActive: Boolean,
            costs: NetworkCosts = NetworkCosts.withoutTimetable(),
            avoidTransferAt: Set<String> = emptySet(),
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
                        val backward = forward.asReversed()
                        val nodeA = GraphNode(a, line.id, layer)
                        val nodeB = GraphNode(b, line.id, layer)
                        val minutesAB = costs.rideMinutes(line, forward.map(stationsById::getValue))
                        val minutesBA = costs.rideMinutes(line, backward.map(stationsById::getValue))
                        addEdge(nodeA, GraphEdge.Ride(nodeB, minutesAB, forward.drop(1)))
                        addEdge(nodeB, GraphEdge.Ride(nodeA, minutesBA, backward.drop(1)))
                    }
                }

                // Cambio de tren Roja ↔ Verde: solo donde se detienen ambos (estaciones Común). Los
                // trenes se alternan, así que el de la otra ruta pasa un intervalo después.
                if (layers.size == 2) {
                    val wait = costs.headwayMinutes(line.id)
                    val penalty = options.expressTrainChangePenaltyMinutes
                    line.stationIds
                        .filter { effectiveExpressType(stationsById.getValue(it), line.id) == ExpressType.COMUN }
                        .forEach { id ->
                            val roja = GraphNode(id, line.id, ExpressType.ROJA)
                            val verde = GraphNode(id, line.id, ExpressType.VERDE)
                            addEdge(roja, GraphEdge.Transfer(verde, wait, TransferReason.EXPRESS_TRAIN_CHANGE, penalty))
                            addEdge(verde, GraphEdge.Transfer(roja, wait, TransferReason.EXPRESS_TRAIN_CHANGE, penalty))
                        }
                }
            }

            // Combinaciones entre líneas dentro de la misma estación: caminata más espera del
            // próximo tren de la otra línea.
            adjacency.keys.groupBy { it.stationId }.values.forEach { nodesHere ->
                for (from in nodesHere) for (to in nodesHere) {
                    if (from.line != to.line) {
                        val minutes = costs.walkMinutes(from.stationId, from.line, to.line) + costs.waitMinutes(to.line, to.trainRoute)
                        val avoid = if (from.stationId in avoidTransferAt) AVOID_TRANSFER_PENALTY else 0.0
                        addEdge(from, GraphEdge.Transfer(to, minutes, TransferReason.LINE_CHANGE, options.transferPenaltyMinutes + avoid))
                    }
                }
            }

            return MetroGraph(
                stationsById = stationsById,
                linesById = operational.associateBy { it.id },
                expressActive = expressActive,
                costs = costs,
                adjacency = adjacency,
            )
        }
    }
}
