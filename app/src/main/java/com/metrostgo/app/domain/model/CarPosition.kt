package com.metrostgo.app.domain.model

/** Zona del tren recomendada para subir ("mejor vagón"). */
enum class CarPosition(val label: String) {
    FRONT("Primeros vagones"),
    MIDDLE("Vagones centrales"),
    BACK("Últimos vagones"),
}
