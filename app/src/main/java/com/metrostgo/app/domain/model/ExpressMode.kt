package com.metrostgo.app.domain.model

/** Cómo decide la app si calcula rutas con Ruta Expresa. */
enum class ExpressMode(val label: String) {
    /** Según el horario: lunes a viernes 06:00–09:00 y 18:00–21:00. */
    AUTO("Automática (horario punta)"),

    /** Siempre con Ruta Expresa (útil para planificar un viaje en punta). */
    ALWAYS("Siempre activa"),

    /** Nunca: todos los trenes se detienen en todas las estaciones. */
    NEVER("Desactivada"),
}
