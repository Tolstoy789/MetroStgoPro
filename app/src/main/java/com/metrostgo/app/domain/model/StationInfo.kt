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

/**
 * Primer y último tren para un tipo de día.
 *
 * @property line Línea del horario; null en el horario general de la red.
 * @property towardsStationId Terminal hacia la que va el tren ("Dirección …"); null en el horario general.
 */
data class ServiceHours(
    val dayType: DayType,
    val firstTrain: LocalTime,
    val lastTrain: LocalTime,
    val line: LineId? = null,
    val towardsStationId: String? = null,
)

/**
 * Información complementaria de una estación.
 *
 * @property servicesAreProvisional true mientras los servicios no estén verificados con Metro.
 * @property hoursAreProvisional true si [hours] es el horario general de la red (no hay horario
 * oficial por estación en los datos vigentes).
 * @property hoursSource De dónde salen [hours] cuando no son provisorios, por ejemplo la versión del GTFS.
 */
data class StationInfo(
    val stationId: String,
    val services: Set<StationService>,
    val servicesAreProvisional: Boolean,
    val hours: List<ServiceHours>,
    val hoursAreProvisional: Boolean,
    val notes: List<String> = emptyList(),
    val hoursSource: String? = null,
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
