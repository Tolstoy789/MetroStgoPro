package com.metrostgo.app.domain.model

import java.time.LocalDate
import java.time.LocalTime

/** Sentido de viaje en una línea: [FORWARD] va hacia [MetroLine.terminalB] y [BACKWARD] hacia [MetroLine.terminalA]. */
enum class Direction {
    FORWARD,
    BACKWARD;

    companion object {
        fun of(line: MetroLine, fromId: String, toId: String): Direction =
            if (line.indexOf(toId) > line.indexOf(fromId)) FORWARD else BACKWARD
    }
}

/**
 * Horarios oficiales de Metro, sacados del GTFS que publica DTPM (programa de operación de la
 * red). Los datos vienen resumidos: tiempo en movimiento por tramo, detención por estación,
 * frecuencia por hora y primer/último tren con pasajeros en cada estación.
 *
 * @property feed Versión del GTFS, por ejemplo "GTFS DTPM V171.20261114".
 * @property validFrom Fecha desde la que rige ese GTFS.
 * @property validUntil Última fecha de su calendario. Después se siguen usando estos horarios
 * hasta que llegue un paquete de datos con un GTFS nuevo.
 * @property transferWalkSeconds Caminata de andén a andén en cada combinación, según los
 * recorridos ("pathways") del GTFS: el camino más corto desde cada zona de embarque del andén de
 * llegada hasta el andén de la otra línea (mediana entre esas zonas), sin esperas.
 */
data class Timetable(
    val feed: String,
    val validFrom: LocalDate,
    val validUntil: LocalDate,
    val lines: Map<LineId, LineTimetable>,
    val transferWalkSeconds: Map<TransferKey, Int> = emptyMap(),
) {
    init {
        require(!validUntil.isBefore(validFrom)) { "El horario termina antes de empezar" }
    }

    fun line(id: LineId): LineTimetable? = lines[id]

    fun walkSeconds(stationId: String, from: LineId, to: LineId): Int? = transferWalkSeconds[TransferKey(stationId, from, to)]

    /**
     * Primer y último tren en [stationId] para cada línea, sentido y tipo de día con datos. Las
     * terminales solo tienen el sentido que sale de ellas.
     */
    fun serviceHours(stationId: String, lines: List<MetroLine>): List<ServiceHours> = buildList {
        for (line in lines) {
            val index = line.indexOf(stationId)
            val schedule = this@Timetable.lines[line.id] ?: continue
            if (index < 0) continue
            for (direction in Direction.entries) {
                val towards = if (direction == Direction.FORWARD) line.terminalB else line.terminalA
                if (towards == stationId) continue
                for (dayType in DayType.entries) {
                    val (first, last) = schedule.firstAndLast(dayType, direction, index) ?: continue
                    add(ServiceHours(dayType, first, last, line.id, towards))
                }
            }
        }
    }
}

data class TransferKey(val stationId: String, val from: LineId, val to: LineId)

/**
 * Horario de una línea. Las listas siguen el orden de [MetroLine.stationIds]: el tramo i va de la
 * estación i a la i+1.
 *
 * @property runForward Segundos en movimiento en cada tramo yendo hacia terminalB (mediana de
 * todos los viajes del GTFS que lo recorren sin saltarse estaciones).
 * @property runBackward Lo mismo yendo hacia terminalA.
 * @property dwellForward Segundos con puertas abiertas en cada estación yendo hacia terminalB;
 * null donde no hay dato (las terminales).
 * @property passThroughSavingSeconds Lo que ahorra un tren de Ruta Expresa por cada estación que
 * pasa sin detenerse (detención más frenado y aceleración), medido en los viajes expresos.
 * @property headways Minutos entre trenes por tipo de día, una entrada por hora desde las
 * [FIRST_HEADWAY_HOUR]:00. En horario expreso es la frecuencia en las estaciones Comunes.
 * @property service Primer y último tren que admite pasajeros en cada estación, por tipo de día y
 * sentido, en minutos desde la medianoche.
 */
data class LineTimetable(
    val runForward: List<Int>,
    val runBackward: List<Int>,
    val dwellForward: List<Int?>,
    val dwellBackward: List<Int?>,
    val passThroughSavingSeconds: Int? = null,
    val headways: Map<DayType, List<Double>> = emptyMap(),
    val service: Map<DayType, Map<Direction, ServiceTimes>> = emptyMap(),
) {
    init {
        require(runForward.size == runBackward.size) { "Los tramos de ida y vuelta no coinciden" }
        require(dwellForward.size == runForward.size + 1 && dwellBackward.size == dwellForward.size) {
            "Las detenciones no coinciden con los tramos"
        }
        headways.values.forEach { require(it.size == HEADWAY_HOURS) { "La frecuencia necesita $HEADWAY_HOURS horas" } }
        service.values.flatMap { it.values }.forEach {
            require(it.first.size == dwellForward.size && it.last.size == dwellForward.size) { "El horario no cubre todas las estaciones" }
        }
    }

    val stationCount: Int get() = dwellForward.size

    /** Detención típica de la línea: se usa en las terminales y donde falta el dato. */
    val typicalDwellSeconds: Double = (dwellForward + dwellBackward).filterNotNull().sorted().let { values ->
        if (values.isEmpty()) DEFAULT_DWELL_SECONDS else values[values.size / 2].toDouble()
    }

    /** Segundos en movimiento en el tramo entre las estaciones [segment] y [segment] + 1. */
    fun runSeconds(segment: Int, direction: Direction): Int =
        if (direction == Direction.FORWARD) runForward[segment] else runBackward[segment]

    fun dwellSeconds(index: Int, direction: Direction): Double =
        (if (direction == Direction.FORWARD) dwellForward[index] else dwellBackward[index])?.toDouble() ?: typicalDwellSeconds

    /** Minutos entre trenes a la hora [time]; antes de las 06:00 y después de las 22:59 se usa la hora más cercana. */
    fun headwayMinutes(dayType: DayType, time: LocalTime): Double? {
        val values = headways[dayType] ?: return null
        val index = (time.hour - FIRST_HEADWAY_HOUR).coerceIn(0, HEADWAY_HOURS - 1)
        return values[index]
    }

    /** Primer y último tren en la estación [index]; null si el GTFS no trae trenes con pasajeros ahí. */
    fun firstAndLast(dayType: DayType, direction: Direction, index: Int): Pair<LocalTime, LocalTime>? {
        val times = service[dayType]?.get(direction) ?: return null
        val first = times.first[index] ?: return null
        val last = times.last[index] ?: return null
        return minutesToTime(first) to minutesToTime(last)
    }

    /** Minutos desde la medianoche del último tren con pasajeros, o null sin dato. */
    fun lastDepartureMinutes(dayType: DayType, direction: Direction, index: Int): Int? =
        service[dayType]?.get(direction)?.last?.get(index)

    /** Minutos desde la medianoche del primer tren con pasajeros, o null sin dato. */
    fun firstDepartureMinutes(dayType: DayType, direction: Direction, index: Int): Int? =
        service[dayType]?.get(direction)?.first?.get(index)

    companion object {
        const val FIRST_HEADWAY_HOUR = 6
        const val HEADWAY_HOURS = 17
        const val DEFAULT_DWELL_SECONDS = 22.0

        fun minutesToTime(minutes: Int): LocalTime = LocalTime.of((minutes / 60) % 24, minutes % 60)
    }
}

/** Minutos desde la medianoche del primer y último tren en cada estación (null = sin trenes con pasajeros). */
data class ServiceTimes(val first: List<Int?>, val last: List<Int?>)
