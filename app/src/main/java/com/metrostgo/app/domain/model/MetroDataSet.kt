package com.metrostgo.app.domain.model

import java.time.LocalDate

/**
 * Datos de la red con los que trabaja la app: líneas, estaciones, feriados y tarifas.
 *
 * Vienen del catálogo embebido en el APK o de un paquete descargado más nuevo, así los cambios
 * de la red (feriados del año siguiente, una estación nueva, otra clasificación de Ruta Expresa,
 * un alza de tarifas) llegan sin instalar una versión nueva.
 *
 * @property version Versión creciente con forma aaaammddnn, por ejemplo 2026121201.
 * @property holidaysCoveredUntil Última fecha con feriados cargados.
 */
data class MetroDataSet(
    val version: Long,
    val source: Source,
    val lines: List<MetroLine>,
    val stations: List<Station>,
    val holidays: Map<LocalDate, String>,
    val holidaysCoveredUntil: LocalDate,
    val fares: FareTable,
) {
    enum class Source(val label: String) {
        BUNDLED("incluidos en la app"),
        DOWNLOADED("descargados"),
    }
}
