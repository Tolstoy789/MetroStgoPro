package com.metrostgo.app.domain.model

/**
 * Clasificación de Ruta Expresa de una estación (Líneas 2, 4 y 5).
 *
 * En horario punta (lunes a viernes 06:00–09:00 y 18:00–21:00) cada tren circula como
 * ruta [ROJA] o ruta [VERDE]: se detiene en las estaciones de su color y en todas las [COMUN].
 */
enum class ExpressType(val label: String) {
    ROJA("Ruta Roja"),
    VERDE("Ruta Verde"),
    COMUN("Estación Común");

    /** true si un tren de la ruta [trainRoute] se detiene en una estación de este tipo. */
    fun isServedBy(trainRoute: ExpressType): Boolean = when (this) {
        COMUN -> true
        else -> this == trainRoute || trainRoute == COMUN
    }

    /** Ruta de tren necesaria para detenerse aquí; null significa que sirve cualquier tren. */
    val requiredTrainRoute: ExpressType?
        get() = if (this == COMUN) null else this

    companion object {
        /**
         * Indica si un viaje entre estaciones de estos tipos exige cambiar de tren
         * en una estación Común intermedia (Roja → Verde o Verde → Roja).
         */
        fun requiresTrainChange(origin: ExpressType?, destination: ExpressType?): Boolean =
            (origin == ROJA && destination == VERDE) || (origin == VERDE && destination == ROJA)
    }
}
