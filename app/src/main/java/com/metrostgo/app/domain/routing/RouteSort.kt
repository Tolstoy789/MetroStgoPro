package com.metrostgo.app.domain.routing

import com.metrostgo.app.domain.model.RouteResult

/** Cómo ordenar la ruta recomendada y sus alternativas. No filtra: solo cambia cuál va primero. */
enum class RouteSort(val label: String) {
    FASTEST("Más rápida"),
    FEWER_TRANSFERS("Menos combinaciones"),
    LESS_WALKING("Menos caminata");

    /** Ordena [routes]; en empate gana la más rápida y después la que llegó primero. */
    fun sort(routes: List<RouteResult>): List<RouteResult> = when (this) {
        FASTEST -> routes.sortedBy { it.totalMinutes }
        FEWER_TRANSFERS -> routes.sortedWith(compareBy<RouteResult>({ it.lineChanges + it.expressTrainChanges.size }, { it.totalMinutes }))
        LESS_WALKING -> routes.sortedWith(compareBy<RouteResult>({ it.walkMinutes.roundTenths() }, { it.totalMinutes }))
    }

    companion object {
        /**
         * Ventajas de [route] frente a las demás de [routes], para las etiquetas de cada tarjeta.
         * Solo cuenta una ventaja si alguna otra ruta es peor en eso.
         */
        fun advantages(route: RouteResult, routes: List<RouteResult>): List<RouteSort> {
            if (routes.size < 2) return emptyList()
            fun changes(r: RouteResult) = r.lineChanges + r.expressTrainChanges.size
            return buildList {
                if (routes.all { route.totalMinutes <= it.totalMinutes + TIE_MINUTES } && routes.any { it.totalMinutes > route.totalMinutes + TIE_MINUTES }) {
                    add(FASTEST)
                }
                if (routes.all { changes(route) <= changes(it) } && routes.any { changes(it) > changes(route) }) add(FEWER_TRANSFERS)
                val walk = route.walkMinutes.roundTenths()
                if (routes.all { walk <= it.walkMinutes.roundTenths() } && routes.any { it.walkMinutes.roundTenths() > walk }) add(LESS_WALKING)
            }
        }

        /** Diferencias menores a esto no cuentan como "más rápida". */
        private const val TIE_MINUTES = 0.5

        private fun Double.roundTenths(): Double = Math.round(this * 10) / 10.0
    }
}
