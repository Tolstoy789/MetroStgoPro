package com.metrostgo.app.domain.assistant

import java.text.Normalizer

/** Normalización común para comparar lo que escribe o dicta el usuario con los nombres de estaciones. */
object SearchText {
    private val DIACRITICS = Regex("\\p{Mn}+")
    private val APOSTROPHES = Regex("['’`´]")
    private val NON_ALNUM = Regex("[^a-z0-9:]+")

    /** Palabras que no distinguen una estación de otra ("Plaza de Maipú" ≈ "plaza maipu"). */
    val ARTICLES = setOf("de", "del", "la", "las", "los", "el", "y")

    /** Minúsculas, sin tildes ni apóstrofos, con espacios simples ("Parque O'Higgins" → "parque ohiggins"). */
    fun normalize(text: String): String =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD)
            .replace(DIACRITICS, "")
            .replace(APOSTROPHES, "")
            .replace(NON_ALNUM, " ")
            .trim()
            .replace(Regex(" +"), " ")

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    /** Similitud 0–1 según la distancia de edición (Damerau–Levenshtein restringida). */
    fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val longest = maxOf(a.length, b.length)
        if (longest == 0) return 1.0
        return 1.0 - editDistance(a, b).toDouble() / longest
    }

    fun editDistance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) {
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
                }
            }
        }
        return d[a.length][b.length]
    }
}
