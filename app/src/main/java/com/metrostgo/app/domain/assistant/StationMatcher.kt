package com.metrostgo.app.domain.assistant

import com.metrostgo.app.domain.model.Station

/**
 * Búsqueda tolerante de estaciones: sin tildes, sin artículos, con errores de tipeo y con nombres
 * populares ("usach", "plaza maipu", "la u de chile").
 *
 * Solo devuelve estaciones que existen en los datos: es la red de seguridad para lo que responde
 * el modelo de IA, que nunca puede inventar una estación.
 */
class StationMatcher(stations: List<Station>) {

    data class Match(val station: Station, val score: Double)

    private class Entry(val station: Station, val keys: List<String>)

    /** Una entrada por nombre: si hay dos estaciones con el mismo nombre, gana la que está en servicio. */
    private val entries: List<Entry> = stations
        .groupBy { SearchText.normalize(it.name) }
        .map { (name, sameName) ->
            val station = sameName.firstOrNull { it.isOperational } ?: sameName.first()
            val keys = buildSet {
                add(name)
                add(withoutArticles(name))
                ALIASES.filterValues { it == name }.keys.forEach(::add)
            }.filter { it.isNotEmpty() }
            Entry(station, keys)
        }

    /** Estaciones parecidas a [query], de la más a la menos parecida. */
    fun search(query: String, minScore: Double = SEARCH_THRESHOLD): List<Match> {
        val needles = needles(query)
        if (needles.isEmpty()) return emptyList()
        return entries
            .map { entry -> Match(entry.station, needles.maxOf { score(it, entry.keys) }) }
            .filter { it.score >= minScore }
            .sortedWith(compareByDescending<Match> { it.score }.thenBy { !it.station.isOperational }.thenBy { it.station.name })
    }

    /** La estación que con seguridad nombra [query], o null si no hay una clara. */
    fun best(query: String): Station? {
        val matches = search(query, BEST_THRESHOLD)
        val first = matches.firstOrNull() ?: return null
        val second = matches.getOrNull(1)
        // Empate entre dos nombres distintos ("santa": Santa Ana, Santa Lucía…): mejor no adivinar.
        if (second != null && first.score < 1.0 && first.score - second.score < 0.03) return null
        return first.station
    }

    /** Puntaje 0–1 de [needle] (ya normalizado) contra la mejor de las [keys] de una estación. */
    internal fun score(needle: String, keys: List<String>): Double = keys.maxOf { key -> scoreKey(needle, key) }

    private fun scoreKey(needle: String, key: String): Double {
        if (needle == key) return 1.0
        if (needle.length >= 3 && key.startsWith(needle)) return 0.9 + 0.05 * needle.length / key.length
        val keyTokens = key.split(' ')
        val needleTokens = needle.split(' ').filter { it !in SearchText.ARTICLES }
        if (needleTokens.isEmpty()) return 0.0
        if (needle.length >= 3 && keyTokens.any { it.startsWith(needle) }) return 0.86
        val whole = SearchText.similarity(needle, key)
        // Cada palabra buscada contra la palabra más parecida del nombre (orden indistinto).
        val perToken = needleTokens.map { token ->
            keyTokens.maxOf { keyToken ->
                when {
                    token == keyToken -> 1.0
                    token.length >= 3 && keyToken.startsWith(token) -> 0.92
                    else -> SearchText.similarity(token, keyToken)
                }
            }
        }
        // Palabras del nombre que nadie buscó restan un poco ("maipu" no es "plaza de maipu" completo).
        val significantKeyTokens = keyTokens.count { it !in SearchText.ARTICLES }.coerceAtLeast(1)
        val coverage = needleTokens.size.coerceAtMost(significantKeyTokens).toDouble() / significantKeyTokens
        val tokenScore = perToken.average() * (0.82 + 0.1 * coverage)
        return maxOf(whole, tokenScore)
    }

    /** El texto tal cual y sin "estación"/"metro"/artículo al comienzo ("estación los héroes"). */
    private fun needles(query: String): List<String> {
        val tokens = SearchText.tokens(query)
        val trimmed = tokens.dropWhile { it in LEADING_NOISE }
        return listOf(tokens, trimmed).filter { it.isNotEmpty() }.map { it.joinToString(" ") }.distinct()
    }

    companion object {
        const val SEARCH_THRESHOLD = 0.62
        const val BEST_THRESHOLD = 0.78

        private val LEADING_NOISE = setOf("estacion", "metro", "la", "el", "los", "las")

        private fun withoutArticles(name: String): String =
            name.split(' ').filter { it !in SearchText.ARTICLES }.joinToString(" ")

        /** Nombres populares → nombre normalizado de la estación. */
        val ALIASES: Map<String, String> = mapOf(
            "usach" to "universidad de santiago",
            "u de santiago" to "universidad de santiago",
            "u santiago" to "universidad de santiago",
            "u de chile" to "universidad de chile",
            "u chile" to "universidad de chile",
            "uchile" to "universidad de chile",
            "u catolica" to "universidad catolica",
            "la catolica" to "universidad catolica",
            "pac" to "presidente pedro aguirre cerda",
            "pedro aguirre cerda" to "presidente pedro aguirre cerda",
            "maipu" to "plaza de maipu",
            "puente alto" to "plaza de puente alto",
            "quilicura" to "plaza quilicura",
            "la pintana" to "plaza la pintana",
            "estadio" to "estadio nacional",
            "ohiggins" to "parque ohiggins",
            "parque ohiggins" to "parque ohiggins",
            "cal y canto" to "puente cal y canto",
            "sotero del rio" to "hospital sotero del rio",
            "el pino" to "hospital el pino",
            "escuela militar" to "escuela militar",
            "plaza italia" to "baquedano",
            "costanera" to "tobalaba",
            "costanera center" to "tobalaba",
            "mall plaza vespucio" to "bellavista de la florida",
            "plaza vespucio" to "bellavista de la florida",
            "mall florida center" to "vicente valdes",
            "florida center" to "vicente valdes",
            "mall plaza oeste" to "lo ovalle",
            "terminal sur" to "universidad de santiago",
            "terminal alameda" to "universidad de santiago",
            "estacion central" to "estacion central",
            "aeropuerto" to "pajaritos",
            "buses al aeropuerto" to "pajaritos",
            "mercado central" to "puente cal y canto",
            "vega" to "patronato",
            "la vega" to "patronato",
            "cerro santa lucia" to "santa lucia",
            "barrio italia" to "santa isabel",
        )
    }
}
