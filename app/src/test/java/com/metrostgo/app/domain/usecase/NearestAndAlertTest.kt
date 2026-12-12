package com.metrostgo.app.domain.usecase

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.GeoPoint
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteSearchResult
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NearestAndAlertTest {

    private val repo = PackMetroNetworkRepository(BundledDataProvider)

    @Test
    fun `las tres mas cercanas a la Plaza de Armas`() = runTest {
        val result = FindNearestStationsUseCase(repo)(GeoPoint(-33.43783, -70.65045))
        assertEquals(3, result.size)
        assertEquals("plaza-de-armas", result.first().station.id)
        assertTrue(result.first().distanceMeters < 250)
        assertTrue(result.zipWithNext().all { (a, b) -> a.distanceMeters <= b.distanceMeters })
        assertTrue(result.all { it.station.isOperational })
    }

    @Test
    fun `minutos a pie`() {
        assertEquals(1, FindNearestStationsUseCase.walkingMinutes(10.0))
        assertEquals(17, FindNearestStationsUseCase.walkingMinutes(1000.0))
    }

    @Test
    fun `plan de alerta con combinacion`() = runTest {
        val route = (
            FindRouteUseCase(repo, GetBestCarUseCase(FakeBestCarRepository()), PackHolidayCalendar(BundledDataProvider))(
                "pajaritos", "plaza-de-puente-alto", RouteOptions(), LocalDateTime.of(2026, 12, 14, 12, 0),
            ) as RouteSearchResult.Found
            ).route
        val plan = BuildAlightingAlertPlanUseCase(repo)(route, alertStopsBefore = 1, vibrate = true)
        assertEquals("pajaritos", plan.stops.first().stationId)
        assertEquals("plaza-de-puente-alto", plan.stops.last().stationId)
        assertEquals("las-mercedes", plan.alertStop.stationId)
        assertTrue(plan.stops.zipWithNext().all { (a, b) -> b.minutesFromStart > a.minutesFromStart })
        // La alerta usa un modelo un 10 % más rápido que la ruta: si se equivoca, avisa antes.
        assertTrue(
            "${plan.totalMinutes} vs ${route.totalMinutes}",
            plan.totalMinutes in (0.85 * route.totalMinutes)..(0.95 * route.totalMinutes),
        )
        assertEquals(plan.stops.map { it.stationId }.distinct().size, plan.stops.size)
    }
}
