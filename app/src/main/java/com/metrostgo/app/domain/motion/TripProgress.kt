package com.metrostgo.app.domain.motion

import kotlin.math.abs

/**
 * Avance de un viaje con alerta de bajada.
 *
 * El reloj usa los minutos estimados de cada parada ([minutes], 0 = origen) desplazados por
 * [State.shiftMinutes]. Lo corrigen el botón "Pasé una estación" y, si está activa, la detección
 * de paradas por movimiento, con una regla de seguridad: **una parada detectada solo puede
 * adelantar el aviso, nunca atrasarlo**. La única corrección hacia atrás es la espera en el
 * andén del origen, medida con la partida del tren (antes de detectar cualquier llegada); si el
 * aviso ya había sonado, vuelve a sonar a tiempo.
 *
 * Errores de la detección (una parada que no se notó, un frenado en el túnel) solo pueden
 * hacer que el aviso llegue antes: una llegada se acepta si pasó al menos la mitad del tramo
 * desde la última parada confirmada, y se asigna a la parada esperada más cercana (en empate,
 * a la siguiente).
 */
class TripProgress(
    private val minutes: List<Double>,
    alertIndex: Int,
    initial: State = State(),
) {
    init {
        require(minutes.size >= 2) { "El viaje necesita al menos origen y destino" }
    }

    private val last = minutes.lastIndex
    private val alertIndex = alertIndex.coerceIn(1, last)

    data class State(
        val shiftMinutes: Double = 0.0,
        /** Próxima parada que espera el reloj. */
        val nextIndex: Int = 1,
        /** Última parada confirmada por detección o por el botón (0 = origen). */
        val lastConfirmedIndex: Int = 0,
        val lastConfirmedAtMinutes: Double = 0.0,
        val alerted: Boolean = false,
        val originCalibrated: Boolean = false,
        val arrivalsDetected: Int = 0,
        val advancedByDetection: Int = 0,
        val finished: Boolean = false,
    )

    sealed interface Update {
        /** Avisar que hay que bajarse: estás en [stopIndex] y faltan [stopsLeft] paradas. */
        data class Alert(val stopIndex: Int, val stopsLeft: Int) : Update

        /** Se llegó al destino. */
        data object Finished : Update
    }

    /** Qué se hizo con un evento de movimiento (para el registro de prueba). */
    enum class Decision(val label: String) {
        ADVANCED("adelantó el reloj"),
        TRACKED("confirmó la parada sin cambiar el reloj"),
        TOO_EARLY("ignorada: demasiado pronto tras la parada anterior"),
        CALIBRATED("descontó la espera en el andén"),
        IGNORED("ignorada"),
    }

    data class Outcome(val decision: Decision, val stopIndex: Int?, val updates: List<Update> = emptyList())

    var state: State = initial
        private set

    val isFinished: Boolean get() = state.finished

    /** Minuto del viaje en que el reloj llega a la próxima parada; null si terminó. */
    fun timerDeadline(): Double? = if (state.finished) null else minutes[state.nextIndex] + state.shiftMinutes

    /** Al retomar tras un reinicio, salta las paradas que el reloj ya debió pasar. */
    fun resume(elapsedMinutes: Double) {
        if (state.finished) return
        val due = (1..last).firstOrNull { minutes[it] + state.shiftMinutes > elapsedMinutes } ?: last
        state = state.copy(nextIndex = maxOf(state.nextIndex, due).coerceIn(1, last))
    }

    /** El reloj llegó a la próxima parada. */
    fun onTimer(): List<Update> = if (state.finished) emptyList() else arrive(state.nextIndex)

    /** "Pasé una estación": el viaje está en la parada que esperaba el reloj. */
    fun onManualAdvance(elapsedMinutes: Double): List<Update> {
        if (state.finished) return emptyList()
        val index = state.nextIndex
        state = state.copy(
            shiftMinutes = elapsedMinutes - minutes[index],
            lastConfirmedIndex = index,
            lastConfirmedAtMinutes = elapsedMinutes,
        )
        return arrive(index)
    }

    /** El tren se detuvo en el minuto [arrivalMinutes] del viaje. */
    fun onArrival(arrivalMinutes: Double): Outcome {
        val from = state.lastConfirmedIndex + 1
        if (state.finished || from > last) return Outcome(Decision.IGNORED, null)
        val minGap = MIN_GAP_FRACTION * (minutes[from] - minutes[from - 1])
        if (arrivalMinutes - state.lastConfirmedAtMinutes < minGap) return Outcome(Decision.TOO_EARLY, null)

        val until = maxOf(from, state.nextIndex)
        val index = (from..until).minWithOrNull(
            compareBy<Int> { abs(arrivalMinutes - expectedAt(it)) }.thenByDescending { it },
        ) ?: from
        state = state.copy(arrivalsDetected = state.arrivalsDetected + 1)

        if (index == state.nextIndex && arrivalMinutes < expectedAt(index)) {
            // El tren va adelantado respecto del reloj: se adelanta el aviso.
            state = state.copy(
                shiftMinutes = arrivalMinutes - minutes[index],
                lastConfirmedIndex = index,
                lastConfirmedAtMinutes = arrivalMinutes,
                advancedByDetection = state.advancedByDetection + 1,
            )
            return Outcome(Decision.ADVANCED, index, arrive(index))
        }
        state = state.copy(lastConfirmedIndex = index, lastConfirmedAtMinutes = arrivalMinutes)
        return Outcome(Decision.TRACKED, index)
    }

    /**
     * El tren partió en el minuto [departureMinutes]. Solo se usa para la partida desde el origen:
     * descuenta la espera en el andén, que el reloj no puede conocer.
     */
    fun onDeparture(departureMinutes: Double): Outcome {
        val s = state
        if (s.finished || s.originCalibrated || s.arrivalsDetected > 0 || s.lastConfirmedIndex > 0) {
            return Outcome(Decision.IGNORED, null)
        }
        if (departureMinutes > MAX_PLATFORM_WAIT_MINUTES || departureMinutes <= s.shiftMinutes) {
            state = s.copy(originCalibrated = true)
            return Outcome(Decision.IGNORED, 0)
        }
        // El tren recién sale del origen: el reloj vuelve a la primera parada. Un aviso que sonó
        // antes (en el andén o al partir) se adelantó: vuelve a sonar a la hora correcta.
        state = s.copy(
            shiftMinutes = departureMinutes,
            nextIndex = 1,
            lastConfirmedAtMinutes = departureMinutes,
            originCalibrated = true,
            alerted = false,
        )
        return Outcome(Decision.CALIBRATED, 0)
    }

    private fun expectedAt(index: Int): Double = minutes[index] + state.shiftMinutes

    private fun arrive(index: Int): List<Update> {
        val updates = mutableListOf<Update>()
        if (!state.alerted && index >= alertIndex) {
            state = state.copy(alerted = true)
            updates += Update.Alert(index, last - index)
        }
        state = if (index >= last) {
            updates += Update.Finished
            state.copy(nextIndex = last, finished = true)
        } else {
            state.copy(nextIndex = index + 1)
        }
        return updates
    }

    companion object {
        /** Una llegada antes de la mitad del tramo se descarta (frenado en el túnel o ruido). */
        const val MIN_GAP_FRACTION = 0.5

        /** Más que esto en el andén no se descuenta: probablemente la alerta se activó en otro momento. */
        const val MAX_PLATFORM_WAIT_MINUTES = 20.0
    }
}
