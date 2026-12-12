package com.metrostgo.app.domain.model

/** Estado operativo de una línea. Solo [OPERATIONAL] participa en el cálculo de rutas. */
enum class LineStatus {
    /** En servicio comercial. */
    OPERATIONAL,

    /** Obras en curso; se dibuja punteada en el mapa. */
    UNDER_CONSTRUCTION,

    /** Proyecto aprobado sin obras de túnel avanzadas; se dibuja punteada en el mapa. */
    PLANNED;

    val isFuture: Boolean get() = this != OPERATIONAL
}
