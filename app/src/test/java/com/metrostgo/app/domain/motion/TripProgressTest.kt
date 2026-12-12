package com.metrostgo.app.domain.motion

import com.metrostgo.app.domain.motion.TripProgress.Decision
import com.metrostgo.app.domain.motion.TripProgress.Update
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TripProgressTest {

    /** Origen, 3 paradas intermedias y destino, cada 2 minutos. Aviso en la parada 3 (una antes). */
    private fun trip() = TripProgress(listOf(0.0, 2.0, 4.0, 6.0, 8.0), alertIndex = 3)

    @Test
    fun `solo con el reloj avisa una parada antes y termina en el destino`() {
        val progress = trip()
        val deadlines = mutableListOf<Double>()
        val updates = mutableListOf<Update>()
        while (!progress.isFinished) {
            deadlines += progress.timerDeadline()!!
            updates += progress.onTimer()
        }
        assertEquals(listOf(2.0, 4.0, 6.0, 8.0), deadlines)
        assertEquals(listOf(Update.Alert(3, 1), Update.Finished), updates)
        assertNull(progress.timerDeadline())
    }

    @Test
    fun `el boton corrige el reloj`() {
        val progress = trip()
        progress.onManualAdvance(1.5)
        assertEquals(3.5, progress.timerDeadline()!!, 1e-9)
    }

    @Test
    fun `una llegada antes de lo esperado adelanta el aviso`() {
        val progress = trip()
        val outcome = progress.onArrival(1.6)
        assertEquals(Decision.ADVANCED, outcome.decision)
        assertEquals(1, outcome.stopIndex)
        assertEquals(3.6, progress.timerDeadline()!!, 1e-9)
    }

    @Test
    fun `una llegada atrasada nunca atrasa el aviso`() {
        val progress = trip()
        progress.onTimer() // el reloj ya pasó la parada 1 en el minuto 2
        val outcome = progress.onArrival(2.4)
        assertEquals(Decision.TRACKED, outcome.decision)
        assertEquals(1, outcome.stopIndex)
        assertEquals(4.0, progress.timerDeadline()!!, 1e-9)
    }

    @Test
    fun `una llegada demasiado pronto se ignora`() {
        val progress = trip()
        assertEquals(Decision.TOO_EARLY, progress.onArrival(0.5).decision)
        progress.onArrival(1.8)
        assertEquals(Decision.TOO_EARLY, progress.onArrival(2.3).decision)
        assertEquals(3.8, progress.timerDeadline()!!, 1e-9)
    }

    @Test
    fun `tras una parada no detectada se recupera con la siguiente`() {
        val progress = trip()
        assertEquals(Decision.ADVANCED, progress.onArrival(1.8).decision) // parada 1
        progress.onTimer() // parada 2 (el detector no la notó), minuto 3,8
        val outcome = progress.onArrival(5.2) // parada 3, antes que el reloj (5,8)
        assertEquals(Decision.ADVANCED, outcome.decision)
        assertEquals(3, outcome.stopIndex)
        assertEquals(listOf(Update.Alert(3, 1)), outcome.updates)
        assertEquals(7.2, progress.timerDeadline()!!, 1e-9)
    }

    @Test
    fun `descuenta la espera en el anden y vuelve a avisar a tiempo`() {
        val progress = TripProgress(listOf(0.0, 1.0, 2.0), alertIndex = 1)
        assertEquals(listOf(Update.Alert(1, 1)), progress.onTimer()) // sonó en el andén, minuto 1
        val outcome = progress.onDeparture(3.0)
        assertEquals(Decision.CALIBRATED, outcome.decision)
        assertEquals(4.0, progress.timerDeadline()!!, 1e-9)
        assertEquals(listOf(Update.Alert(1, 1)), progress.onTimer())
        assertEquals(listOf(Update.Finished), progress.onTimer())
    }

    @Test
    fun `la partida solo se usa al salir del origen`() {
        val afterArrival = trip()
        afterArrival.onArrival(1.8)
        assertEquals(Decision.IGNORED, afterArrival.onDeparture(2.2).decision)

        val tooLate = trip()
        assertEquals(Decision.IGNORED, tooLate.onDeparture(TripProgress.MAX_PLATFORM_WAIT_MINUTES + 1).decision)
        assertEquals(Decision.IGNORED, tooLate.onDeparture(1.0).decision) // ya no se calibra dos veces

        val twice = trip()
        assertEquals(Decision.CALIBRATED, twice.onDeparture(1.0).decision)
        assertEquals(Decision.IGNORED, twice.onDeparture(2.0).decision)
    }

    @Test
    fun `retoma tras un reinicio sin repetir el aviso`() {
        val progress = trip()
        repeat(3) { progress.onTimer() }
        val restored = TripProgress(listOf(0.0, 2.0, 4.0, 6.0, 8.0), alertIndex = 3, initial = progress.state)
        restored.resume(elapsedMinutes = 7.0)
        assertEquals(8.0, restored.timerDeadline()!!, 1e-9)
        assertEquals(listOf(Update.Finished), restored.onTimer())

        val late = TripProgress(listOf(0.0, 2.0, 4.0, 6.0, 8.0), alertIndex = 3)
        late.resume(elapsedMinutes = 5.0)
        assertEquals(6.0, late.timerDeadline()!!, 1e-9)
        assertEquals(listOf(Update.Alert(3, 1)), late.onTimer())
    }

    @Test
    fun `la deteccion nunca deja el aviso mas tarde que el reloj`() {
        val minutes = listOf(0.0, 1.5, 3.2, 4.6, 6.4, 8.0, 9.9, 11.3)
        val random = java.util.Random(3)
        repeat(200) {
            val progress = TripProgress(minutes, alertIndex = 6)
            var clock = 0.0
            var alertedAt: Double? = null
            while (!progress.isFinished) {
                val deadline = progress.timerDeadline()!!
                // Llegadas al azar, adelantadas o atrasadas respecto del reloj.
                val event = clock + random.nextDouble() * (deadline - clock + 1.0)
                val updates = if (event < deadline) {
                    clock = event
                    progress.onArrival(event).updates
                } else {
                    clock = deadline
                    progress.onTimer()
                }
                if (alertedAt == null && updates.any { it is Update.Alert }) alertedAt = clock
                assertTrue(progress.state.shiftMinutes <= 0.0)
            }
            val at = alertedAt
            assertTrue("aviso en $at", at != null && at <= minutes[6] + 1e-9)
        }
    }
}
