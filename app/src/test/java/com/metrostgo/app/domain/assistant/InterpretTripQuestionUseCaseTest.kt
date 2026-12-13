package com.metrostgo.app.domain.assistant

import com.metrostgo.app.data.pack.BundledDataProvider
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import com.metrostgo.app.domain.usecase.InterpretTripQuestionUseCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpretTripQuestionUseCaseTest {

    private class FakeAssistant(status: AssistantStatus, private val answer: TripRequest?) : OnDeviceAssistant {
        override val status: StateFlow<AssistantStatus> = MutableStateFlow(status)
        override val downloadedBytes: StateFlow<Long> = MutableStateFlow(0L)
        override val engineName: String = "Gemma 4 E2B"
        var calls = 0
        var lastNames: List<String> = emptyList()
        override suspend fun refreshStatus() = Unit
        override suspend fun download() = Unit
        override suspend fun interpret(question: String, stationNames: List<String>): TripRequest? {
            calls++
            lastNames = stationNames
            return answer
        }
    }

    private val repo = PackMetroNetworkRepository(BundledDataProvider)

    @Test
    fun `sin modelo usa las reglas`() = runTest {
        val assistant = FakeAssistant(AssistantStatus.UNAVAILABLE, null)
        val r = InterpretTripQuestionUseCase(repo, assistant)("de pajaritos a la moneda")
        assertEquals(0, assistant.calls)
        assertEquals(InterpretationSource.RULES, r.source)
        assertEquals("pajaritos", r.origin?.id)
        assertEquals("la-moneda", r.destination?.id)
    }

    @Test
    fun `la IA entiende lugares y se valida contra la red`() = runTest {
        val assistant = FakeAssistant(
            AssistantStatus.AVAILABLE,
            TripRequest(originText = "Universidad de Santiago", destinationText = "Tobalaba", fewerTransfers = true, expressMode = ExpressMode.NEVER),
        )
        val r = InterpretTripQuestionUseCase(repo, assistant)("del terminal de buses al costanera center, sin combinar mucho")
        assertEquals(1, assistant.calls)
        assertTrue("La Moneda" in assistant.lastNames)
        assertEquals(InterpretationSource.ON_DEVICE_AI, r.source)
        assertEquals("Gemma 4 E2B", r.engineName)
        assertEquals("universidad-de-santiago", r.origin?.id)
        assertEquals("tobalaba", r.destination?.id)
        assertTrue(r.fewerTransfers)
        assertEquals(ExpressMode.NEVER, r.expressMode)
    }

    @Test
    fun `una estacion inventada por la IA se descarta y completan las reglas`() = runTest {
        val assistant = FakeAssistant(AssistantStatus.AVAILABLE, TripRequest(originText = "Estación Inventada Norte", destinationText = "La Moneda"))
        val r = InterpretTripQuestionUseCase(repo, assistant)("de pajaritos a la moneda")
        assertEquals("pajaritos", r.origin?.id)
        assertEquals("la-moneda", r.destination?.id)
    }

    @Test
    fun `si la IA falla quedan las reglas`() = runTest {
        val assistant = FakeAssistant(AssistantStatus.AVAILABLE, null)
        val r = InterpretTripQuestionUseCase(repo, assistant)("de los heroes a baquedano")
        assertEquals(InterpretationSource.RULES, r.source)
        assertEquals("los-heroes", r.origin?.id)
        assertEquals("baquedano", r.destination?.id)
    }

    @Test
    fun `pregunta vacia`() = runTest {
        val r = InterpretTripQuestionUseCase(repo, FakeAssistant(AssistantStatus.AVAILABLE, null))("  ")
        assertNull(r.origin)
        assertNull(r.destination)
    }
}
