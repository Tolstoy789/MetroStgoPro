package com.metrostgo.app.domain.motion

import kotlin.math.exp
import kotlin.math.sqrt

/** Llegada o partida del tren deducida del movimiento del teléfono. */
sealed interface MotionEvent {
    /** Momento estimado (ms, mismo reloj que las muestras). */
    val atMillis: Long

    /** El tren frenó y quedó detenido: llegó a una estación (o se detuvo en el túnel). */
    data class Arrival(override val atMillis: Long) : MotionEvent

    /** El tren aceleró después de estar detenido y siguió en marcha. */
    data class Departure(override val atMillis: Long) : MotionEvent
}

/** Resumen de cada segundo, para el registro de prueba. */
data class MotionSecond(val atMillis: Long, val sustained: Double, val vibration: Double, val state: Char)

/**
 * Detecta paradas del tren con el acelerómetro lineal (aceleración sin gravedad, en m/s²).
 *
 * Bajo tierra no hay GPS, pero cada llegada a una estación deja una huella clara: el tren frena
 * (~1 m/s² sostenido varios segundos), queda quieto (sin la vibración de la marcha) y vuelve a
 * acelerar. Se separan dos señales sin importar cómo esté orientado el teléfono:
 * - **sostenida:** el vector filtrado con una constante de [Config.sustainedTauSeconds]; sube al
 *   frenar o acelerar y casi no cambia con la vibración ni con movimientos de la mano de ida y vuelta.
 * - **vibración:** lo que queda al restar un filtro rápido ([Config.fastTauSeconds]), en valor
 *   RMS; alta con el tren en marcha (y al caminar) y muy baja con el tren detenido.
 *
 * Una llegada exige un frenado de al menos [Config.minPushMillis] seguido de quietud por
 * [Config.minStillMillis]. Una partida exige quietud, una aceleración y luego marcha (sin quietud)
 * por [Config.departureConfirmMillis]. Los umbrales son una primera estimación: se ajustan con el
 * registro de prueba en terreno.
 */
class StopDetector(private val config: Config = Config()) {

    data class Config(
        val sustainedTauSeconds: Double = 2.0,
        val fastTauSeconds: Double = 0.25,
        val vibrationTauSeconds: Double = 0.5,
        /** Frenado o aceleración del tren: unos 0,8 a 1,3 m/s². */
        val pushThreshold: Double = 0.45,
        val minPushMillis: Long = 3_000,
        val stillVibration: Double = 0.06,
        val stillSustained: Double = 0.15,
        val minStillMillis: Long = 10_000,
        /** El frenado termina pocos segundos antes de quedar quieto. */
        val maxPushToStillMillis: Long = 20_000,
        /** La aceleración empieza poco después de terminar la quietud. */
        val maxStillToPushMillis: Long = 5_000,
        /** Tras partir el tren sigue en marcha; si queda quieto era un frenado, no una partida. */
        val departureConfirmMillis: Long = 20_000,
        val cancelDepartureStillMillis: Long = 5_000,
        /** Tiempo para que se asienten los filtros al empezar o tras un corte de datos. */
        val warmUpMillis: Long = 2_000,
        val maxGapMillis: Long = 2_000,
    )

    private var firstAt = Long.MIN_VALUE
    private var lastAt = Long.MIN_VALUE
    private var lpX = 0.0
    private var lpY = 0.0
    private var lpZ = 0.0
    private var fastX = 0.0
    private var fastY = 0.0
    private var fastZ = 0.0
    private var vib2 = 0.0

    private var pushStart: Long? = null
    private var pushQualified = false
    private var lastPushEnd: Long? = null

    private var stillStart: Long? = null
    private var arrivalFired = false
    private var lastStillEnd: Long? = null
    private var lastStillMillis = 0L

    private var pendingDepartureAt: Long? = null
    private var pendingDepartureConfirmAt = 0L

    // Promedios del segundo en curso.
    private var secondStart = Long.MIN_VALUE
    private var secondSustained = 0.0
    private var secondVibration = 0.0
    private var secondSamples = 0
    private var secondState = '-'

    /** Recibe el resumen de cada segundo (opcional, para el registro). */
    var onSecond: ((MotionSecond) -> Unit)? = null

    /** Procesa una muestra; devuelve un evento cuando se confirma una llegada o una partida. */
    fun process(atMillis: Long, x: Float, y: Float, z: Float): MotionEvent? {
        if (lastAt == Long.MIN_VALUE || atMillis - lastAt > config.maxGapMillis || atMillis < lastAt) {
            reset(atMillis, x, y, z)
            return null
        }
        val dt = (atMillis - lastAt) / 1000.0
        lastAt = atMillis
        val a = 1 - exp(-dt / config.sustainedTauSeconds)
        lpX += a * (x - lpX)
        lpY += a * (y - lpY)
        lpZ += a * (z - lpZ)
        val sustained = sqrt(lpX * lpX + lpY * lpY + lpZ * lpZ)
        val f = 1 - exp(-dt / config.fastTauSeconds)
        fastX += f * (x - fastX)
        fastY += f * (y - fastY)
        fastZ += f * (z - fastZ)
        val rx = x - fastX
        val ry = y - fastY
        val rz = z - fastZ
        val b = 1 - exp(-dt / config.vibrationTauSeconds)
        vib2 += b * (rx * rx + ry * ry + rz * rz - vib2)
        val vibration = sqrt(vib2)

        if (atMillis - firstAt < config.warmUpMillis) {
            recordSecond(atMillis, sustained, vibration, '-')
            return null
        }

        val isPush = sustained >= config.pushThreshold
        val isStill = !isPush && vibration < config.stillVibration && sustained < config.stillSustained
        var event: MotionEvent? = null

        // Frenados y aceleraciones sostenidos.
        if (isPush) {
            val start = pushStart ?: atMillis.also { pushStart = it }
            if (atMillis - start >= config.minPushMillis) pushQualified = true
        } else {
            pushStart?.let { start -> if (pushQualified) onPushEnded(start, atMillis) }
            pushStart = null
            pushQualified = false
        }
        if (pushQualified) lastPushEnd = atMillis

        // Quietud.
        if (isStill) {
            val start = stillStart ?: atMillis.also { stillStart = it }
            val stillFor = atMillis - start
            val push = lastPushEnd
            if (!arrivalFired && stillFor >= config.minStillMillis && push != null && start - push <= config.maxPushToStillMillis) {
                arrivalFired = true
                // El fin del frenado está más cerca del momento en que el tren se detuvo que el inicio de la quietud.
                event = MotionEvent.Arrival(push)
            }
            if (pendingDepartureAt != null && stillFor >= config.cancelDepartureStillMillis) pendingDepartureAt = null
        } else {
            stillStart?.let { start ->
                lastStillEnd = atMillis
                lastStillMillis = atMillis - start
            }
            stillStart = null
            arrivalFired = false
        }

        val departure = pendingDepartureAt
        if (departure != null && event == null && atMillis >= pendingDepartureConfirmAt) {
            pendingDepartureAt = null
            event = MotionEvent.Departure(departure)
        }

        recordSecond(atMillis, sustained, vibration, if (isPush) 'P' else if (isStill) 'S' else 'M')
        return event
    }

    private fun onPushEnded(start: Long, end: Long) {
        val stillEnd = lastStillEnd ?: return
        if (lastStillMillis >= config.minStillMillis && start - stillEnd in 0..config.maxStillToPushMillis) {
            pendingDepartureAt = start
            pendingDepartureConfirmAt = end + config.departureConfirmMillis
        }
    }

    private fun reset(atMillis: Long, x: Float, y: Float, z: Float) {
        firstAt = atMillis
        lastAt = atMillis
        lpX = x.toDouble()
        lpY = y.toDouble()
        lpZ = z.toDouble()
        fastX = lpX
        fastY = lpY
        fastZ = lpZ
        vib2 = 0.0
        pushStart = null
        pushQualified = false
        lastPushEnd = null
        stillStart = null
        arrivalFired = false
        lastStillEnd = null
        lastStillMillis = 0L
        pendingDepartureAt = null
    }

    private fun recordSecond(atMillis: Long, sustained: Double, vibration: Double, state: Char) {
        val listener = onSecond ?: return
        if (secondStart == Long.MIN_VALUE) secondStart = atMillis
        if (atMillis - secondStart >= 1_000 && secondSamples > 0) {
            listener(MotionSecond(secondStart, secondSustained / secondSamples, secondVibration / secondSamples, secondState))
            secondStart = atMillis
            secondSustained = 0.0
            secondVibration = 0.0
            secondSamples = 0
            secondState = '-'
        }
        secondSustained += sustained
        secondVibration += vibration
        secondSamples++
        // Un segundo con frenado o aceleración se marca así aunque haya muestras de otro tipo.
        if (state == 'P' || secondState == '-' || (state == 'M' && secondState == 'S')) secondState = state
    }
}
