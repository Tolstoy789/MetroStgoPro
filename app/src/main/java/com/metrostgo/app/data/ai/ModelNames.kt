package com.metrostgo.app.data.ai

/** Nombre corto del modelo a partir del archivo, para mostrarlo en la app. */
object ModelNames {
    /** "gemma-4-E2B-it.litertlm" → "Gemma 4 E2B"; "Gemma3-1B-IT_q4.litertlm" → "Gemma 3 1B". */
    fun displayName(fileName: String): String {
        val base = fileName.substringBeforeLast('.').replace('_', '-')
        val match = Regex("(?i)gemma-?(\\d+n?)(?:-(e?\\d+b))?").find(base) ?: return "Modelo propio"
        val version = match.groupValues[1]
        val size = match.groupValues[2].uppercase()
        return listOf("Gemma", version, size).filter { it.isNotEmpty() }.joinToString(" ")
    }
}
