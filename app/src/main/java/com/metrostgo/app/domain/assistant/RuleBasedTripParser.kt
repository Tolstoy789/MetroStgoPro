package com.metrostgo.app.domain.assistant

import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.Station
import java.time.LocalTime

/**
 * Interpreta preguntas en español sin modelo de IA: busca nombres de estaciones en el texto
 * (tolerando errores) y decide cuál es el origen y cuál el destino por la palabra que los antecede
 * ("desde", "de" → origen; "a", "hasta", "para" → destino).
 *
 * Funciona en cualquier teléfono y es el respaldo cuando el modelo local no está disponible.
 */
class RuleBasedTripParser(private val matcher: StationMatcher) {

    private enum class Role { ORIGIN, DESTINATION }

    private data class Mention(val station: Station, val start: Int, val end: Int, val score: Double, val role: Role?)

    fun parse(question: String): TripInterpretation {
        var text = " ${SearchText.normalize(question)} "
        val departure = parseTime(text)
        val fewerTransfers = FEWER_TRANSFERS.any { it.containsMatchIn(text) }
        val expressMode = when {
            NO_EXPRESS.containsMatchIn(text) -> ExpressMode.NEVER
            WITH_EXPRESS.containsMatchIn(text) -> ExpressMode.ALWAYS
            else -> null
        }
        val fromHere = FROM_HERE.containsMatchIn(text)
        // Lo ya entendido no puede confundirse con una estación ("a las 18:30", "sin expresa").
        (listOf(TIME, TIME_BARE, NO_EXPRESS, WITH_EXPRESS, FROM_HERE) + FEWER_TRANSFERS).forEach { text = text.replace(it, " | ") }

        val mentions = findMentions(text.trim().split(' ').filter { it.isNotEmpty() })
        var origin = mentions.firstOrNull { it.role == Role.ORIGIN }
        var destination = mentions.firstOrNull { it.role == Role.DESTINATION && it.station != origin?.station }
        val unassigned = mentions.filter { it != origin && it != destination && it.station != origin?.station && it.station != destination?.station }
        when {
            origin == null && destination == null -> {
                // "pajaritos la moneda": en orden; una sola estación se toma como destino.
                if (unassigned.size >= 2 && !fromHere) {
                    origin = unassigned[0]
                    destination = unassigned[1]
                } else {
                    destination = unassigned.firstOrNull()
                }
            }
            destination == null -> destination = unassigned.firstOrNull()
            origin == null && !fromHere -> origin = unassigned.firstOrNull()
        }
        return TripInterpretation(
            origin = origin?.station,
            destination = destination?.station,
            fromCurrentLocation = fromHere && origin == null,
            fewerTransfers = fewerTransfers,
            expressMode = expressMode,
            departureTime = departure,
            source = InterpretationSource.RULES,
        )
    }

    private fun findMentions(tokens: List<String>): List<Mention> {
        val candidates = mutableListOf<Mention>()
        for (start in tokens.indices) {
            for (end in start + 1..minOf(tokens.size, start + MAX_SPAN)) {
                val span = tokens.subList(start, end)
                if ("|" in span) break
                if (span.first() in EDGE_WORDS || span.last() in EDGE_WORDS) continue
                if (span.all { it in STOP_WORDS || it in SearchText.ARTICLES }) continue
                val spanText = span.joinToString(" ")
                if (spanText.length < 3) continue
                val match = matcher.search(spanText, MENTION_THRESHOLD).firstOrNull() ?: continue
                candidates += Mention(match.station, start, end, match.score, roleBefore(tokens, start))
            }
        }
        // Las coincidencias más seguras (y más largas) primero, sin superponerse.
        val chosen = mutableListOf<Mention>()
        candidates
            .sortedWith(compareByDescending<Mention> { it.score }.thenByDescending { it.end - it.start })
            .forEach { candidate ->
                val overlaps = chosen.any { candidate.start < it.end && it.start < candidate.end }
                val repeated = chosen.any { it.station == candidate.station }
                if (!overlaps && !repeated) chosen += candidate
            }
        return chosen.sortedBy { it.start }
    }

    private fun roleBefore(tokens: List<String>, start: Int): Role? {
        var i = start - 1
        while (i >= 0 && tokens[i] in SKIP_BEFORE) i--
        val word = tokens.getOrNull(i) ?: return null
        return when (word) {
            in ORIGIN_MARKERS -> Role.ORIGIN
            in DESTINATION_MARKERS -> Role.DESTINATION
            "en" -> if (tokens.getOrNull(i - 1) in setOf("estoy", "subo", "subir", "tomo", "tomar", "entro")) Role.ORIGIN else null
            else -> null
        }
    }

    private fun parseTime(text: String): LocalTime? {
        TIME_BARE.find(text)?.takeIf { TIME.find(text) == null }?.let { bare ->
            val (h, m) = bare.destructured
            return if (h.toInt() <= 23 && m.toInt() <= 59) LocalTime.of(h.toInt(), m.toInt()) else null
        }
        val match = TIME.find(text) ?: return null
        var hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = when {
            match.groupValues[2].isNotEmpty() -> match.groupValues[2].toInt()
            match.groupValues[3] == "media" -> 30
            match.groupValues[3] == "cuarto" -> 15
            else -> 0
        }
        val period = match.groupValues[4]
        if (hour < 12 && (period == "pm" || "tarde" in period || "noche" in period)) hour += 12
        if (hour == 12 && (period == "am" || "manana" in period)) hour = 0
        if (hour > 23 || minute > 59) return null
        return LocalTime.of(hour, minute)
    }

    companion object {
        const val MENTION_THRESHOLD = 0.84
        private const val MAX_SPAN = 5

        private val ORIGIN_MARKERS = setOf("desde", "de", "del", "salgo", "saliendo", "parto", "partiendo")
        private val DESTINATION_MARKERS = setOf("a", "al", "hasta", "hacia", "para", "llegar", "ir", "voy", "destino")
        private val SKIP_BEFORE = setOf("la", "el", "los", "las", "estacion", "metro")

        /** Palabras con que una estación no empieza ni termina. */
        private val EDGE_WORDS = ORIGIN_MARKERS + DESTINATION_MARKERS + setOf("en", "y", "o", "que", "por", "con", "sin", "la", "el", "los", "las")

        /** Palabras frecuentes en una pregunta que nunca son una estación por sí solas. */
        private val STOP_WORDS = setOf(
            "como", "llego", "llegar", "quiero", "ir", "voy", "necesito", "tengo", "puedo", "me", "mi", "tomar", "tomo",
            "estacion", "metro", "linea", "tren", "ruta", "viaje", "viajar", "mejor", "rapido", "rapida", "hoy", "manana",
            "tarde", "noche", "ahora", "favor", "porfa", "hola", "donde", "cual", "cuanto", "demora", "hasta", "desde",
            "estoy", "aqui", "aca", "salir", "salgo", "camino", "centro",
        )

        private val TIME = Regex(
            "\\b(?:a las|a la|para las|para la|tipo|como a las|cerca de las|salgo a las|saliendo a las)\\s+(\\d{1,2})" +
                "(?:\\s*(?::|h|\\.)\\s*(\\d{2})|\\s+y\\s+(media|cuarto))?" +
                "(?:\\s*(am|pm|hrs|horas|de la manana|de la tarde|de la noche))?\\b",
        )
        private val TIME_BARE = Regex("\\b(\\d{1,2}):(\\d{2})\\b")
        private val FEWER_TRANSFERS = listOf(
            Regex("\\b(?:sin|menos|pocas?|poco|evitar|evita|evitando|minimo de|minimas?|ningun|ninguna|no quiero)\\s+(?:\\w+\\s+){0,2}?(?:transbordos?|combinaciones?|combinar|cambios? de linea|transbordar)\\b"),
            Regex("\\b(?:directo|sin cambiarme|sin cambiar de linea)\\b"),
        )
        private val NO_EXPRESS = Regex("\\b(?:sin|no|evitar|evita)\\s+(?:\\w+\\s+){0,2}?expres[ao]\\b")
        private val WITH_EXPRESS = Regex("\\b(?:con|en|usando|por|tomando)\\s+(?:la\\s+|el\\s+)?(?:ruta\\s+|tren\\s+)?expres[ao]\\b")
        private val FROM_HERE = Regex("\\b(?:desde aqui|desde aca|de aqui|de aca|donde estoy|mi ubicacion|cerca de mi|mas cercana|estacion cercana)\\b")
    }
}
