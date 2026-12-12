package com.metrostgo.app.domain.model

import java.time.LocalDateTime
import java.time.LocalTime

/** Avisos operativos que acompañan a una ruta. */
sealed interface RouteNotice {
    /** El Metro está cerrado a la hora de salida. */
    data class MetroClosed(val opensAt: LocalDateTime) : RouteNotice

    /** La llegada estimada es posterior al cierre: probablemente no alcance el último tren. */
    data class ArrivesAfterClosing(val closingTime: LocalTime) : RouteNotice

    /**
     * El viaje termina en la última media hora de servicio y tiene combinaciones: metro.cl advierte
     * que cerca del cierre podrían no alcanzarse todas.
     */
    data class ClosingSoon(val closingTime: LocalTime) : RouteNotice

    /** Feriado en horario que normalmente sería punta: no hay Ruta Expresa. */
    data class HolidayNoExpress(val holidayName: String) : RouteNotice
}
