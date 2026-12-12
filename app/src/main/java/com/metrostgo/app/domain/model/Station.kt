package com.metrostgo.app.domain.model

/**
 * Estación de la red.
 *
 * @property id Identificador estable (slug), por ejemplo "los-heroes".
 * @property lines Líneas en servicio que pasan por la estación.
 * @property plannedLines Líneas futuras (L7, L8, L9) que tendrán parada aquí.
 * @property expressTypes Clasificación de Ruta Expresa por línea. Una estación sin entrada para
 * una línea con expresa (por ejemplo el tramo L2 La Cisterna–Hospital El Pino) es atendida por
 * todos los trenes.
 * @property isLocationApproximate true para estaciones futuras cuya ubicación es una estimación
 * a partir del cruce de calles anunciado.
 */
data class Station(
    val id: String,
    val name: String,
    val lines: Set<LineId>,
    val geo: GeoPoint,
    val grid: GridPosition,
    val plannedLines: Set<LineId> = emptySet(),
    val expressTypes: Map<LineId, ExpressType> = emptyMap(),
    val commune: String? = null,
    val isLocationApproximate: Boolean = false,
) {
    init {
        require(lines.isNotEmpty() || plannedLines.isNotEmpty()) { "La estación $id no tiene líneas" }
        require(expressTypes.keys.all { it in lines }) { "La estación $id tiene expresa en una línea que no la atiende" }
    }

    val isOperational: Boolean get() = lines.isNotEmpty()

    /** Estación de combinación entre dos o más líneas en servicio. */
    val isTransfer: Boolean get() = lines.size > 1

    val allLines: Set<LineId> get() = lines + plannedLines

    fun expressTypeOn(line: LineId): ExpressType? = expressTypes[line]
}
