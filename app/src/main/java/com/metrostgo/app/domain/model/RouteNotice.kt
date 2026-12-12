package com.metrostgo.app.domain.model

import java.time.LocalDateTime
import java.time.LocalTime

/** Avisos operativos que acompañan a una ruta. */
sealed interface RouteNotice {
    /**
     * El Metro está cerrado a la hora de salida.
     * @property firstTrain Primer tren desde el origen en el sentido del viaje, si el horario oficial lo trae.
     */
    data class MetroClosed(val opensAt: LocalDateTime, val firstTrain: LocalDateTime? = null) : RouteNotice

    /**
     * Según el horario oficial, al llegar a [stationId] ya pasó el último tren de [line] en el
     * sentido del viaje ([lastDeparture]).
     */
    data class MissesLastTrain(val stationId: String, val line: LineId, val lastDeparture: LocalTime) : RouteNotice

    /**
     * Se alcanza el último tren por poco: hay que salir a más tardar a las [leaveBy]. [stationId] y
     * [line] indican el tren que pone el límite y [lastDeparture] la hora en que pasa.
     */
    data class LastTrainSoon(
        val leaveBy: LocalTime,
        val stationId: String,
        val line: LineId,
        val lastDeparture: LocalTime,
    ) : RouteNotice

    /** La llegada estimada es posterior al cierre: probablemente no alcance el último tren (sin horario oficial). */
    data class ArrivesAfterClosing(val closingTime: LocalTime) : RouteNotice

    /**
     * El viaje termina en la última media hora de servicio y tiene combinaciones: metro.cl advierte
     * que cerca del cierre podrían no alcanzarse todas (sin horario oficial).
     */
    data class ClosingSoon(val closingTime: LocalTime) : RouteNotice

    /** Feriado en horario que normalmente sería punta: no hay Ruta Expresa. */
    data class HolidayNoExpress(val holidayName: String) : RouteNotice
}
