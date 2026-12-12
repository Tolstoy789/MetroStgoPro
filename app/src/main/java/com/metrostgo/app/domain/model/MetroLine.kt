package com.metrostgo.app.domain.model

/**
 * Línea de Metro.
 *
 * @property stationIds Estaciones en orden físico, desde [terminalA] hasta [terminalB].
 * @property colorArgb Color de la línea en formato ARGB (0xAARRGGBB), listo para `Color(colorArgb)`.
 * @property hasExpressService true si la línea opera Ruta Expresa (L2, L4 y L5).
 * @property expectedOpening Año estimado de apertura para líneas futuras; null si ya opera.
 */
data class MetroLine(
    val id: LineId,
    val displayName: String,
    val colorArgb: Long,
    val status: LineStatus,
    val stationIds: List<String>,
    val hasExpressService: Boolean = false,
    val expectedOpening: String? = null,
) {
    init {
        require(stationIds.size >= 2) { "La línea ${id.code} necesita al menos dos estaciones" }
        require(stationIds.distinct().size == stationIds.size) { "La línea ${id.code} repite estaciones" }
    }

    val terminalA: String get() = stationIds.first()
    val terminalB: String get() = stationIds.last()
    val isOperational: Boolean get() = status == LineStatus.OPERATIONAL

    fun indexOf(stationId: String): Int = stationIds.indexOf(stationId)

    fun contains(stationId: String): Boolean = stationId in stationIds

    /** Pares de estaciones consecutivas, útiles para construir el grafo y dibujar tramos. */
    fun adjacentPairs(): List<Pair<String, String>> = stationIds.zipWithNext()

    /** Terminal hacia la que se viaja al ir de [fromId] a [toId] por esta línea. */
    fun directionTerminal(fromId: String, toId: String): String {
        val from = indexOf(fromId)
        val to = indexOf(toId)
        require(from >= 0 && to >= 0) { "Las estaciones no pertenecen a ${id.code}" }
        return if (to > from) terminalB else terminalA
    }

    /** Estaciones recorridas entre dos estaciones de la línea, ambos extremos incluidos. */
    fun stationsBetween(fromId: String, toId: String): List<String> {
        val from = indexOf(fromId)
        val to = indexOf(toId)
        require(from >= 0 && to >= 0) { "Las estaciones no pertenecen a ${id.code}" }
        return if (from <= to) stationIds.subList(from, to + 1) else stationIds.subList(to, from + 1).asReversed()
    }
}
