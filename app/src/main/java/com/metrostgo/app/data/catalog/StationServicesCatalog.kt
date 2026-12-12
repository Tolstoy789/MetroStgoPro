package com.metrostgo.app.data.catalog

import com.metrostgo.app.domain.model.DayType
import com.metrostgo.app.domain.model.ServiceHours
import com.metrostgo.app.domain.model.StationService
import java.time.LocalTime

/**
 * Servicios y horarios de estaciones.
 *
 * PROVISORIO: Metro no publica un listado descargable de servicios por estación. Solo se
 * incluyen conexiones intermodales conocidas; bicicleteros Línea Cero, ascensores y Bibliometro
 * quedan sin datos hasta verificarlos en metro.cl o en terreno.
 *
 * Horario de la red (metro.cl, 12-dic-2026): lunes a viernes 06:00–23:00, sábado 06:30–23:00,
 * domingo y festivos 07:30–23:00. Metro no publica primer/último tren por estación, así que se
 * usa el horario de la red como aproximación.
 */
internal object StationServicesCatalog {

    val networkHours: List<ServiceHours> = listOf(
        ServiceHours(DayType.WEEKDAY, LocalTime.of(6, 0), LocalTime.of(23, 0)),
        ServiceHours(DayType.SATURDAY, LocalTime.of(6, 30), LocalTime.of(23, 0)),
        ServiceHours(DayType.SUNDAY_HOLIDAY, LocalTime.of(7, 30), LocalTime.of(23, 0)),
    )

    /** Conexiones intermodales conocidas (provisorio, por verificar). */
    val services: Map<String, Set<StationService>> = mapOf(
        "la-cisterna" to setOf(StationService.INTERMODAL),
        "bellavista-de-la-florida" to setOf(StationService.INTERMODAL),
        "del-sol" to setOf(StationService.INTERMODAL),
        "estacion-central" to setOf(StationService.INTERMODAL),
        "lo-valledor" to setOf(StationService.INTERMODAL),
        "presidente-pedro-aguirre-cerda" to setOf(StationService.INTERMODAL),
        "pajaritos" to setOf(StationService.INTERMODAL),
    )

    /** Notas por estación (provisorio). */
    val notes: Map<String, List<String>> = mapOf(
        "estacion-central" to listOf("Conexión con trenes EFE en la Estación Central (por verificar)."),
        "lo-valledor" to listOf("Combinación con Tren Nos (por verificar)."),
        "presidente-pedro-aguirre-cerda" to listOf("Combinación con Tren Nos (por verificar)."),
        "pajaritos" to listOf("Terminal de buses hacia el aeropuerto y Valparaíso (por verificar)."),
    )
}
