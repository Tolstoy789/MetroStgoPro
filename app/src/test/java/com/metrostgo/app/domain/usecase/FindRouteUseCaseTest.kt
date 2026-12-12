package com.metrostgo.app.domain.usecase

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.BestCarSource
import com.metrostgo.app.domain.model.CarPosition
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RouteOptions
import com.metrostgo.app.domain.model.RouteSearchResult
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FindRouteUseCaseTest {

    private val bestCars = FakeBestCarRepository()
    private val useCase = FindRouteUseCase(PackMetroNetworkRepository(BundledDataProvider), GetBestCarUseCase(bestCars), PackHolidayCalendar(BundledDataProvider))

    @Test
    fun `modo automatico activa expresa solo en punta`() = runTest {
        val peak = useCase("dorsal", "patronato", RouteOptions(ExpressMode.AUTO), LocalDateTime.of(2026, 12, 14, 7, 30))
        val valley = useCase("dorsal", "patronato", RouteOptions(ExpressMode.AUTO), LocalDateTime.of(2026, 12, 14, 12, 0))
        assertTrue((peak as RouteSearchResult.Found).route.expressActive)
        assertFalse((valley as RouteSearchResult.Found).route.expressActive)
    }

    @Test
    fun `mejor vagon usa el dato del usuario y si no estima`() = runTest {
        val at = LocalDateTime.of(2026, 12, 14, 12, 0)
        val first = (useCase("los-heroes", "baquedano", at = at) as RouteSearchResult.Found).route.rides.single()
        assertEquals(BestCarSource.ESTIMATED, first.recommendedCarSource)
        assertEquals(CarPosition.MIDDLE, first.recommendedCar)

        bestCars.saveUserTip("baquedano", LineId.L1, "los-dominicos", CarPosition.FRONT)
        val second = (useCase("los-heroes", "baquedano", at = at) as RouteSearchResult.Found).route.rides.single()
        assertEquals(BestCarSource.USER, second.recommendedCarSource)
        assertEquals(CarPosition.FRONT, second.recommendedCar)
    }
}
