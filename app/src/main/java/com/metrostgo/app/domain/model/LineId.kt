package com.metrostgo.app.domain.model

/**
 * Identificador estable de cada línea de la red. El [code] es el texto corto que se
 * muestra en la interfaz (por ejemplo "L4A").
 */
enum class LineId(val code: String) {
    L1("L1"),
    L2("L2"),
    L3("L3"),
    L4("L4"),
    L4A("L4A"),
    L5("L5"),
    L6("L6"),
    L7("L7"),
    L8("L8"),
    L9("L9");

    companion object {
        fun fromCode(code: String): LineId? = entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}
