package com.metrostgo.app.domain.assistant

import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.Station
import java.time.LocalTime

/**
 * Lo que el modelo de IA entendió de una pregunta, todavía como texto: los nombres se validan
 * después contra las estaciones reales con [StationMatcher].
 *
 * @property expressMode null si la pregunta no dice nada de Ruta Expresa.
 */
data class TripRequest(
    val originText: String? = null,
    val destinationText: String? = null,
    val fromCurrentLocation: Boolean = false,
    val fewerTransfers: Boolean = false,
    val expressMode: ExpressMode? = null,
    val departureTime: LocalTime? = null,
)

/** Quién interpretó la pregunta. */
enum class InterpretationSource(val label: String) {
    ON_DEVICE_AI("IA en el teléfono"),
    RULES("reglas de la app"),
}

/** Pregunta ya traducida a estaciones reales y preferencias para el motor de rutas. */
data class TripInterpretation(
    val origin: Station? = null,
    val destination: Station? = null,
    /** La pregunta parte "desde aquí": usar la estación más cercana si no hay origen. */
    val fromCurrentLocation: Boolean = false,
    val fewerTransfers: Boolean = false,
    val expressMode: ExpressMode? = null,
    val departureTime: LocalTime? = null,
    val source: InterpretationSource = InterpretationSource.RULES,
    /** Motor de IA que interpretó ("Gemini Nano", "Gemma"), si fue la IA. */
    val engineName: String? = null,
) {
    val understoodSomething: Boolean
        get() = origin != null || destination != null || fromCurrentLocation || fewerTransfers ||
            expressMode != null || departureTime != null
}
