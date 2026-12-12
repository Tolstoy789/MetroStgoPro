package com.metrostgo.app.domain.model

/** Zona del tren recomendada para subir ("mejor vagón"). */
enum class CarPosition(val label: String) {
    FRONT("Primeros vagones"),
    MIDDLE("Vagones centrales"),
    BACK("Últimos vagones"),
}

/** Origen de una recomendación de mejor vagón. */
enum class BestCarSource(val label: String) {
    /** Guardada por el usuario a partir de su propia experiencia. */
    USER("Tu dato"),

    /** Estimación genérica provisoria (Metro no publica esta información). */
    ESTIMATED("Estimado (provisorio)"),
}

/**
 * Recomendación de mejor vagón para bajarse en [stationId] viajando por [line] en dirección
 * [directionTerminalId].
 */
data class BestCarTip(
    val stationId: String,
    val line: LineId,
    val directionTerminalId: String,
    val position: CarPosition,
    val source: BestCarSource,
)
