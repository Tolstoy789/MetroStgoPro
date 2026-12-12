package com.metrostgo.app.domain.usecase

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.RouteNotice
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import com.metrostgo.app.domain.routing.OperatingHours
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HolidaysAndNoticesTest {

    private val calendar = PackHolidayCalendar(BundledDataProvider)
    private val findRoute = FindRouteUseCase(PackMetroNetworkRepository(BundledDataProvider), GetBestCarUseCase(FakeBestCarRepository()), calendar)
    private val fares = CalculateFareUseCase(calendar, BundledDataProvider)

    private suspend fun route(from: String, to: String, at: LocalDateTime): RouteResult =
        (findRoute(from, to, RouteOptions(), at) as RouteSearchResult.Found).route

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
    fun `metro cerrado indica la proxima apertura`() = runTest {
        val night = LocalDateTime.of(2026, 12, 14, 23, 30)
        val notice = route("los-heroes", "baquedano", night).notices.single() as RouteNotice.MetroClosed
        assertEquals(LocalDateTime.of(2026, 12, 15, 6, 0), notice.opensAt)
        val dawn = LocalDateTime.of(2026, 12, 13, 6, 45) // domingo
        val sunday = route("los-heroes", "baquedano", dawn).notices.single() as RouteNotice.MetroClosed
        assertEquals(LocalDateTime.of(2026, 12, 13, 7, 30), sunday.opensAt)
    }

    @Test
    fun `aviso si llega despues del cierre`() = runTest {
        val late = LocalDateTime.of(2026, 12, 14, 22, 50)
        val r = route("pajaritos", "plaza-de-puente-alto", late)
        assertEquals(RouteNotice.ArrivesAfterClosing(LocalTime.of(23, 0)), r.notices.single())
    }

    @Test
    fun `aviso de combinaciones cerca del cierre`() = runTest {
        val noon = route("pajaritos", "plaza-de-puente-alto", LocalDateTime.of(2026, 12, 14, 12, 0))
        assertTrue(noon.lineChanges > 0)
        // Salida calculada para llegar a las 22:50, dentro de la última media hora.
        val departure = LocalDateTime.of(2026, 12, 14, 22, 50).minusSeconds((noon.totalMinutes * 60).toLong())
        val late = route("pajaritos", "plaza-de-puente-alto", departure)
        assertEquals(RouteNotice.ClosingSoon(LocalTime.of(23, 0)), late.notices.single())
        // Un viaje directo a la misma hora no genera aviso.
        val direct = route("universidad-de-chile", "plaza-egana", LocalDateTime.of(2026, 12, 14, 22, 30))
        assertEquals(0, direct.lineChanges)
        assertTrue(direct.notices.isEmpty())
    }
}
