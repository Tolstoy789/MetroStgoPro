package com.metrostgo.app.domain.motion

import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Señales sintéticas a 25 Hz que imitan un viaje: el tren frena y acelera a ~1 m/s², vibra en
 * marcha (~0,26 m/s² RMS) y queda quieto en las estaciones (solo ruido del sensor).
 */
class StopDetectorTest {

    private class Trip(seed: Int = 7) {
        private val random = Random(seed)
        private var t = 0L
        val events = mutableListOf<MotionEvent>()
        val detector = StopDetector()

        private fun noise(sigma: Double) = (random.nextDouble() * 2 - 1) * sigma * 1.732

        private fun phase(seconds: Double, sample: (Double) -> Triple<Double, Double, Double>) {
            val end = t + (seconds * 1000).toLong()
            while (t < end) {
                val (x, y, z) = sample((t % 1_000_000) / 1000.0)
                detector.process(t, x.toFloat(), y.toFloat(), z.toFloat())?.let(events::add)
                t += 40
            }
        }

        fun still(s: Double) = phase(s) { Triple(noise(0.015), noise(0.015), noise(0.015)) }
        fun cruise(s: Double) = phase(s) { Triple(noise(0.15), noise(0.15), noise(0.15)) }
        fun brake(s: Double) = phase(s) { Triple(1.0 + noise(0.08), noise(0.08), noise(0.08)) }
        fun accelerate(s: Double) = phase(s) { Triple(-1.0 + noise(0.08), noise(0.08), noise(0.08)) }
        fun walk(s: Double) = phase(s) { sec -> Triple(noise(0.3), noise(0.3), 2.0 * sin(2 * PI * 2.0 * sec) + noise(0.3)) }

        val arrivals get() = events.filterIsInstance<MotionEvent.Arrival>().map { it.atMillis / 1000.0 }
        val departures get() = events.filterIsInstance<MotionEvent.Departure>().map { it.atMillis / 1000.0 }
    }

    @Test
    fun `detecta partida desde el anden y cada llegada`() {
        val trip = Trip()
        trip.still(60.0) // esperando en el andén
        trip.walk(8.0) // sube al tren
        trip.still(15.0) // puertas abiertas
        trip.accelerate(12.0) // parte: t = 83 s
        trip.cruise(70.0)
        trip.brake(12.0) // se detiene en t = 177 s
        trip.still(25.0)
        trip.accelerate(12.0) // parte: t = 202 s
        trip.cruise(60.0)
        trip.brake(12.0) // se detiene en t = 286 s
        trip.still(25.0)

        assertEquals("llegadas ${trip.arrivals}", 2, trip.arrivals.size)
        assertTrue("llegada ${trip.arrivals[0]}", trip.arrivals[0] in 176.0..182.0)
        assertTrue("llegada ${trip.arrivals[1]}", trip.arrivals[1] in 285.0..291.0)
        assertEquals("partidas ${trip.departures}", 2, trip.departures.size)
        assertTrue("partida ${trip.departures[0]}", trip.departures[0] in 83.0..86.0)
        assertTrue("partida ${trip.departures[1]}", trip.departures[1] in 202.0..205.0)
    }

    @Test
    fun `el telefono quieto en la mesa no genera paradas`() {
        val trip = Trip()
        trip.still(300.0)
        assertTrue(trip.events.isEmpty())
    }

    @Test
    fun `caminar no genera paradas`() {
        val trip = Trip()
        trip.walk(120.0)
        trip.still(30.0)
        trip.walk(60.0)
        assertTrue("${trip.events}", trip.events.isEmpty())
    }

    @Test
    fun `una detencion breve en el tunel no cuenta como llegada`() {
        val trip = Trip()
        trip.cruise(60.0)
        trip.brake(8.0)
        trip.still(6.0)
        trip.accelerate(8.0)
        trip.cruise(60.0)
        assertTrue("${trip.events}", trip.events.isEmpty())
    }

    @Test
    fun `una estacion larga cuenta una sola llegada`() {
        val trip = Trip()
        trip.cruise(60.0)
        trip.brake(12.0)
        trip.still(120.0)
        assertEquals(1, trip.arrivals.size)
    }

    @Test
    fun `un frenado seguido de quietud no se confunde con una partida`() {
        val trip = Trip()
        trip.cruise(40.0)
        trip.brake(12.0)
        trip.still(30.0)
        assertTrue("${trip.departures}", trip.departures.isEmpty())
    }

    @Test
    fun `un corte de datos reinicia el detector sin eventos falsos`() {
        val detector = StopDetector()
        val events = mutableListOf<MotionEvent>()
        var t = 0L
        repeat(500) {
            detector.process(t, 1f, 0f, 0f)?.let(events::add)
            t += 40
        }
        t += 10_000
        repeat(500) {
            detector.process(t, 0f, 0f, 0f)?.let(events::add)
            t += 40
        }
        assertTrue("$events", events.isEmpty())
    }

    @Test
    fun `entrega un resumen por segundo para el registro`() {
        val trip = Trip()
        val seconds = mutableListOf<MotionSecond>()
        trip.detector.onSecond = { seconds += it }
        trip.cruise(10.0)
        trip.still(10.0)
        assertTrue(seconds.size in 18..20)
        assertEquals('M', seconds[5].state)
        assertEquals('S', seconds.last().state)
    }
}
