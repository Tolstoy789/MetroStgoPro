package com.metrostgo.app.domain.usecase

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.LineId
import com.metrostgo.app.domain.model.RouteResult
import com.metrostgo.app.domain.model.RouteSearchResult
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RouteAlternativesTest {

    private val useCase = FindRouteUseCase(
        PackMetroNetworkRepository(BundledDataProvider),
        GetBestCarUseCase(FakeBestCarRepository()),
        PackHolidayCalendar(BundledDataProvider),
    )

    /** Lunes 21-dic-2026, 08:12: punta, con Ruta Expresa. */
    private val mondayPeak = LocalDateTime.of(2026, 12, 21, 8, 12)

    private suspend fun found(from: String, to: String, alternatives: Boolean = true): RouteSearchResult.Found =
        useCase(from, to, at = mondayPeak, withAlternatives = alternatives) as RouteSearchResult.Found

    private fun RouteResult.path(): List<String> = rides.map { "${it.line.code}:${it.fromStationId}>${it.toStationId}" }

    @Test
    fun `sin pedirlas no hay alternativas`() = runTest {
        assertTrue(found("vicente-valdes", "escuela-militar", alternatives = false).alternatives.isEmpty())
    }

    @Test
    fun `alternativas distintas y razonables`() = runTest {
        val result = found("vicente-valdes", "escuela-militar")
        val best = result.route
        assertTrue("debería haber al menos una alternativa", result.alternatives.isNotEmpty())
        assertTrue(result.alternatives.size <= FindRouteUseCase.MAX_ALTERNATIVES)
        val paths = (listOf(best) + result.alternatives).map { it.path() }
        assertEquals("sin recorridos repetidos", paths.size, paths.toSet().size)
        result.alternatives.forEach { alt ->
            assertNotEquals(best.path(), alt.path())
            assertTrue(alt.totalMinutes - best.totalMinutes <= maxOf(FindRouteUseCase.MAX_EXTRA_MINUTES, best.totalMinutes * FindRouteUseCase.MAX_EXTRA_RATIO))
            assertEquals("vicente-valdes", alt.originId)
            assertEquals("escuela-militar", alt.destinationId)
        }
        // La recomendada combina en Tobalaba (L4 → L1); alguna alternativa va por la Línea 5.
        assertEquals(listOf(LineId.L4, LineId.L1), best.linesUsed)
        assertTrue(result.alternatives.any { LineId.L5 in it.linesUsed })
    }

    @Test
    fun `viaje directo sin combinaciones no busca alternativas`() = runTest {
        val result = found("tobalaba", "los-heroes")
        assertEquals(0, result.route.lineChanges)
        assertTrue(result.alternatives.isEmpty())
    }
}
