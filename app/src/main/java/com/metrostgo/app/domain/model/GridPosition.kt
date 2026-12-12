package com.metrostgo.app.domain.model

/**
 * Posición normalizada de una estación en el mapa esquemático.
 *
 * [x] y [y] van de 0.0 a 1.0 (origen arriba a la izquierda). La grilla A1–H8 divide el
 * mapa en 8 columnas (A–H, de oeste a este) y 8 filas (1–8, de norte a sur).
 */
data class GridPosition(val x: Float, val y: Float) {
    init {
        require(x in 0f..1f && y in 0f..1f) { "La posición debe estar normalizada entre 0 y 1: ($x, $y)" }
    }

    /** Celda de la grilla, por ejemplo "D4". */
    val cell: String
        get() {
            val column = ('A' + (x * GRID_SIZE).toInt().coerceIn(0, GRID_SIZE - 1))
            val row = (y * GRID_SIZE).toInt().coerceIn(0, GRID_SIZE - 1) + 1
            return "$column$row"
        }

    companion object {
        const val GRID_SIZE = 8
    }
}
