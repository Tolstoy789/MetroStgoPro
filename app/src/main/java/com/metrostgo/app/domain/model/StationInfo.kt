package com.metrostgo.app.domain.model

import java.time.LocalTime

/** Servicios que puede tener una estación. */
enum class StationService(val label: String) {
    BICICLETERO_LINEA_CERO("Bicicletero Línea Cero"),
    INTERMODAL("Intermodal / conexión con buses o trenes"),
    ASCENSOR("Ascensores / accesibilidad"),
    BIBLIOMETRO("Bibliometro"),
}

/** Tipo de día para horarios de servicio. */
enum class DayType(val label: String) {
    WEEKDAY("Lunes a viernes"),
    SATURDAY("Sábado"),
    SUNDAY_HOLIDAY("Domingo y festivos"),
}

/** Horario de primer y último tren para un tipo de día. */
data class ServiceHours(val dayType: DayType, val firstTrain: LocalTime, val lastTrain: LocalTime)

/**
 * Información complementaria de una estación.
 *
 * @property servicesAreProvisional true mientras los servicios no estén verificados con Metro.
 * @property hoursAreProvisional true porque Metro publica el horario de la red y no el de cada
 * estación: el primer y último tren por estación es una aproximación.
 */
data class StationInfo(
    val stationId: String,
    val services: Set<StationService>,
    val servicesAreProvisional: Boolean,
    val hours: List<ServiceHours>,
    val hoursAreProvisional: Boolean,
    val notes: List<String> = emptyList(),
)

/** Ficha completa de una estación, lista para mostrar. */
data class StationDetail(
    val station: Station,
    val lines: List<MetroLine>,
    val info: StationInfo,
    val isFavorite: Boolean,
    /** Nombres de las terminales de cada línea, por id de estación. */
    val terminalNames: Map<String, String> = emptyMap(),
)
