package com.metrostgo.app.data.ai

import com.metrostgo.app.domain.assistant.TripRequest
import com.metrostgo.app.domain.model.ExpressMode
import java.time.LocalTime
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Instrucción para el modelo local y lectura de su respuesta. Sin dependencias de Android, para
 * probarla en la JVM.
 */
object TripPrompt {

    /** Respuesta esperada del modelo; claves en español para que el modelo las siga mejor. */
    @Serializable
    internal data class Answer(
        val origen: String? = null,
        val destino: String? = null,
        val desdeAqui: Boolean? = null,
        val menosCombinaciones: Boolean? = null,
        val expresa: String? = null,
        val hora: String? = null,
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
    }

    fun build(question: String, stationNames: List<String>): String = buildString {
        appendLine("Eres el intérprete de preguntas de una app del Metro de Santiago de Chile.")
        appendLine("Lee la pregunta y responde SOLO con un objeto JSON en una línea, sin explicaciones, con estas claves:")
        appendLine("\"origen\": estación de partida, escrita igual que en la lista, o null.")
        appendLine("\"destino\": estación de llegada, escrita igual que en la lista, o null.")
        appendLine("\"desdeAqui\": true si la persona sale desde donde está ahora.")
        appendLine("\"menosCombinaciones\": true si pide evitar transbordos o combinaciones.")
        appendLine("\"expresa\": \"si\" si pide Ruta Expresa, \"no\" si pide evitarla, o null.")
        appendLine("\"hora\": hora de salida en formato HH:mm de 24 horas, o null.")
        appendLine("Usa solo estaciones de la lista. Si nombra un lugar conocido de Santiago (un mall, una universidad, un hospital), usa la estación de la lista más cercana a ese lugar. Si no sabes, usa null.")
        appendLine("Ejemplo: \"como llego de pajaritos a la moneda sin tanto transbordo\" → {\"origen\":\"Pajaritos\",\"destino\":\"La Moneda\",\"desdeAqui\":false,\"menosCombinaciones\":true,\"expresa\":null,\"hora\":null}")
        append("Estaciones: ")
        appendLine(stationNames.joinToString(", "))
        appendLine("Pregunta: ${question.trim().take(MAX_QUESTION_CHARS)}")
        append("JSON:")
    }

    /** Lee la respuesta del modelo; null si no trae un JSON válido. */
    fun parse(response: String?): TripRequest? {
        if (response.isNullOrBlank()) return null
        val start = response.indexOf('{')
        val end = response.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val answer = runCatching { json.decodeFromString(Answer.serializer(), response.substring(start, end + 1)) }.getOrNull() ?: return null
        return TripRequest(
            originText = answer.origen.clean(),
            destinationText = answer.destino.clean(),
            fromCurrentLocation = answer.desdeAqui == true,
            fewerTransfers = answer.menosCombinaciones == true,
            expressMode = when (answer.expresa?.trim()?.lowercase()) {
                "si", "sí", "true" -> ExpressMode.ALWAYS
                "no", "false" -> ExpressMode.NEVER
                else -> null
            },
            departureTime = answer.hora?.let(::parseTime),
        )
    }

    private fun String?.clean(): String? = this?.trim()?.takeUnless { it.isEmpty() || it.equals("null", ignoreCase = true) }

    private fun parseTime(text: String): LocalTime? {
        val match = Regex("^\\s*(\\d{1,2})[:.h](\\d{2})").find(text) ?: return null
        val (h, m) = match.destructured
        return if (h.toInt() in 0..23 && m.toInt() in 0..59) LocalTime.of(h.toInt(), m.toInt()) else null
    }

    private const val MAX_QUESTION_CHARS = 300
}
