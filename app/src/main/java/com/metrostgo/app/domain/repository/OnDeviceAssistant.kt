package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.assistant.TripRequest
import kotlinx.coroutines.flow.StateFlow

/** Estado del modelo de IA que corre en el teléfono (sin internet). */
enum class AssistantStatus {
    /** Todavía no se consulta. */
    CHECKING,

    /** El teléfono no tiene el modelo: la app usa sus reglas. */
    UNAVAILABLE,

    /** El teléfono puede bajar el modelo (lo hace el sistema, una sola vez). */
    DOWNLOADABLE,
    DOWNLOADING,
    AVAILABLE,
}

/**
 * Modelo de lenguaje local que traduce una pregunta libre a origen, destino y preferencias.
 * El cálculo de la ruta lo sigue haciendo el motor de rutas.
 */
interface OnDeviceAssistant {
    val status: StateFlow<AssistantStatus>

    /** Bytes descargados mientras [status] es [AssistantStatus.DOWNLOADING]. */
    val downloadedBytes: StateFlow<Long>

    /** Vuelve a consultar al sistema si el modelo está disponible. */
    suspend fun refreshStatus()

    /** Pide al sistema que baje el modelo; vuelve cuando termina o falla. */
    suspend fun download()

    /**
     * Interpreta [question] usando solo estaciones de [stationNames]. null si el modelo no está
     * disponible, falla o responde algo que no se puede leer.
     */
    suspend fun interpret(question: String, stationNames: List<String>): TripRequest?
}
