package com.metrostgo.app.data.catalog

import java.time.LocalDate

/**
 * Feriados nacionales de Chile desde diciembre de 2026 hasta fines de 2027.
 *
 * Fuentes (consultadas el 12-dic-2026): 24horas.cl y meganoticias.cl, que coinciden en los 17
 * feriados de 2027 (incluido el viernes 17 de septiembre por la Ley 20.983 y el Día de los Pueblos
 * Indígenas el lunes 21 de junio, día del solsticio). Los feriados regionales (Arica, Chillán) no
 * aplican a Santiago y no se incluyen. Actualizar cada año.
 */
internal object ChileanHolidaysCatalog {
    val holidays: Map<LocalDate, String> = mapOf(
        LocalDate.of(2026, 12, 25) to "Navidad",
        LocalDate.of(2027, 1, 1) to "Año Nuevo",
        LocalDate.of(2027, 3, 26) to "Viernes Santo",
        LocalDate.of(2027, 3, 27) to "Sábado Santo",
        LocalDate.of(2027, 5, 1) to "Día del Trabajo",
        LocalDate.of(2027, 5, 21) to "Día de las Glorias Navales",
        LocalDate.of(2027, 6, 21) to "Día Nacional de los Pueblos Indígenas",
        LocalDate.of(2027, 6, 28) to "San Pedro y San Pablo",
        LocalDate.of(2027, 7, 16) to "Virgen del Carmen",
        LocalDate.of(2027, 8, 15) to "Asunción de la Virgen",
        LocalDate.of(2027, 9, 17) to "Feriado adicional de Fiestas Patrias",
        LocalDate.of(2027, 9, 18) to "Independencia Nacional",
        LocalDate.of(2027, 9, 19) to "Día de las Glorias del Ejército",
        LocalDate.of(2027, 10, 11) to "Encuentro de Dos Mundos",
        LocalDate.of(2027, 10, 31) to "Día de las Iglesias Evangélicas y Protestantes",
        LocalDate.of(2027, 11, 1) to "Día de Todos los Santos",
        LocalDate.of(2027, 12, 8) to "Inmaculada Concepción",
        LocalDate.of(2027, 12, 25) to "Navidad",
    )

    val coveredUntil: LocalDate = LocalDate.of(2027, 12, 31)
}
