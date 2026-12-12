package com.metrostgo.app.domain.usecase

import com.metrostgo.app.data.pack.BundledData
import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.model.RouteNotice
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.routing.OperatingHours
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidaysAndNoticesTest {

    private val calendar = PackHolidayCalendar(BundledDataProvider)
    private val findRoute = FindRouteUseCase(PackMetroNetworkRepository(BundledDataProvider), GetBestCarUseCase(FakeBestCarRepository()), calendar)
    private val fares = CalculateFareUseCase(calendar, BundledDataProvider)

    /** Los mismos datos sin horario oficial: la app vuelve al horario general de la red. */
    private val withoutTimetable = object : MetroDataProvider {
        override val dataSet: StateFlow<MetroDataSet> = MutableStateFlow(BundledData.dataSet.copy(timetable = null))
    }
    private val findRouteWithoutTimetable = FindRouteUseCase(
        PackMetroNetworkRepository(withoutTimetable),
        GetBestCarUseCase(FakeBestCarRepository()),
        PackHolidayCalendar(withoutTimetable),
    )

    private suspend fun route(from: String, to: String, at: LocalDateTime, use: FindRouteUseCase = findRoute): RouteResult =
        (use(from, to, RouteOptions(), at) as RouteSearchResult.Found).route

    @Test
    fun `calendario incluye Navidad 2026 y los 17 feriados de 2027`() {
        assertTrue(calendar.isHoliday(LocalDate.of(2026, 12, 25)))
        assertEquals(17, calendar.holidays.count { it.year == 2027 })
        assertEquals("Feriado adicional de Fiestas Patrias", calendar.holidayName(LocalDate.of(2027, 9, 17)))
        assertFalse(calendar.isHoliday(LocalDate.of(2026, 12, 28)))
    }

    @Test
    fun `navidad en dia habil no tiene expresa ni tarifa punta`() = runTest {
        val christmas = LocalDateTime.of(2026, 12, 25, 8, 0) // viernes
        val r = route("dorsal", "patronato", christmas)
        assertFalse(r.expressActive)
        assertTrue(r.notices.any { it is RouteNotice.HolidayNoExpress })
        val quote = fares(FareProfile.ADULTO, christmas)
        assertEquals(FareBlock.VALLE, quote.block)
        assertEquals(815, quote.amountClp)
    }

    @Test
    fun `navidad abre con horario de domingo`() {
        val hours = OperatingHours(calendar.holidays)
        assertFalse(hours.isOpen(LocalDateTime.of(2026, 12, 25, 7, 0)))
        assertTrue(hours.isOpen(LocalDateTime.of(2026, 12, 25, 7, 30)))
    }

    @Test
    fun `dia habil normal mantiene expresa y punta`() = runTest {
        val monday = LocalDateTime.of(2026, 12, 14, 8, 0)
        val r = route("dorsal", "patronato", monday)
        assertTrue(r.expressActive)
        assertTrue(r.notices.isEmpty())
        assertEquals(895, fares(FareProfile.ADULTO, monday).amountClp)
    }

    @Test
    fun `metro cerrado indica la apertura y el primer tren desde el origen`() = runTest {
        val night = LocalDateTime.of(2026, 12, 14, 23, 30)
        val notice = route("los-heroes", "baquedano", night).notices.single() as RouteNotice.MetroClosed
        assertEquals(LocalDateTime.of(2026, 12, 15, 6, 0), notice.opensAt)
        // El primer tren a Los Dominicos sale de San Pablo a las 06:00 y pasa por Los Héroes a las 06:01.
        assertEquals(LocalDateTime.of(2026, 12, 15, 6, 1), notice.firstTrain)
        val dawn = LocalDateTime.of(2026, 12, 13, 6, 45) // domingo
        val sunday = route("los-heroes", "baquedano", dawn).notices.single() as RouteNotice.MetroClosed
        assertEquals(LocalDateTime.of(2026, 12, 13, 7, 30), sunday.opensAt)
        assertEquals(LocalDateTime.of(2026, 12, 13, 7, 32), sunday.firstTrain)
    }

    @Test
    fun `aviso si no alcanza el ultimo tren de una combinacion`() = runTest {
        val late = LocalDateTime.of(2026, 12, 14, 22, 50)
        val r = route("pajaritos", "plaza-de-puente-alto", late)
        assertTrue(r.lineChanges > 0)
        val notice = r.notices.single() as RouteNotice.MissesLastTrain
        // En Pajaritos todavía pasa la Línea 1: lo que se pierde es el tren de la combinación.
        assertNotEquals("pajaritos", notice.stationId)
        assertTrue(r.rides.drop(1).any { it.fromStationId == notice.stationId && it.line == notice.line })
        assertTrue(notice.lastDeparture.isBefore(LocalTime.of(23, 30)))
    }

    @Test
    fun `avisos de ultimo tren avanzan con la hora de salida`() = runTest {
        // Sin aviso, luego "sal antes de", luego "no alcanzas": nunca retroceden.
        var departure = LocalDateTime.of(2026, 12, 14, 21, 30)
        var lastRank = 0
        var soonSeen = 0
        while (!departure.isAfter(LocalDateTime.of(2026, 12, 14, 22, 55))) {
            val notices = route("pajaritos", "plaza-de-puente-alto", departure).notices
            assertTrue("$departure: $notices", notices.size <= 1)
            val rank = when (val notice = notices.singleOrNull()) {
                null -> 0
                is RouteNotice.LastTrainSoon -> {
                    soonSeen++
                    assertFalse("$departure: $notice", notice.leaveBy.isBefore(departure.toLocalTime()))
                    assertTrue(notice.leaveBy.isBefore(notice.lastDeparture))
                    1
                }
                is RouteNotice.MissesLastTrain -> 2
                else -> error("Aviso inesperado a las $departure: $notice")
            }
            assertTrue("$departure retrocedió de $lastRank a $rank", rank >= lastRank)
            lastRank = rank
            departure = departure.plusMinutes(5)
        }
        assertTrue(soonSeen > 0)
        assertEquals(2, lastRank)
    }

    @Test
    fun `viaje directo con holgura no genera aviso`() = runTest {
        val direct = route("universidad-de-chile", "plaza-egana", LocalDateTime.of(2026, 12, 14, 22, 30))
        assertEquals(0, direct.lineChanges)
        assertEquals(listOf(LineId.L3), direct.linesUsed)
        assertTrue(direct.notices.isEmpty())
    }

    @Test
    fun `sin horario oficial avisa con el cierre general de la red`() = runTest {
        val night = LocalDateTime.of(2026, 12, 14, 23, 30)
        val closed = route("los-heroes", "baquedano", night, findRouteWithoutTimetable).notices.single() as RouteNotice.MetroClosed
        assertEquals(LocalDateTime.of(2026, 12, 15, 6, 0), closed.opensAt)
        assertEquals(null, closed.firstTrain)

        val late = route("pajaritos", "plaza-de-puente-alto", LocalDateTime.of(2026, 12, 14, 22, 50), findRouteWithoutTimetable)
        assertEquals(RouteNotice.ArrivesAfterClosing(LocalTime.of(23, 0)), late.notices.single())

        val noon = route("pajaritos", "plaza-de-puente-alto", LocalDateTime.of(2026, 12, 14, 12, 0), findRouteWithoutTimetable)
        assertTrue(noon.lineChanges > 0)
        // Salida calculada para llegar a las 22:50, dentro de la última media hora.
        val departure = LocalDateTime.of(2026, 12, 14, 22, 50).minusSeconds((noon.totalMinutes * 60).toLong())
        val closing = route("pajaritos", "plaza-de-puente-alto", departure, findRouteWithoutTimetable)
        assertEquals(RouteNotice.ClosingSoon(LocalTime.of(23, 0)), closing.notices.single())
    }
}
