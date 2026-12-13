package com.metrostgo.app.data.ai

import com.metrostgo.app.domain.repository.AssistantStatus
import org.junit.Assert.assertEquals
import org.junit.Test

class ModelNamesTest {

    @Test
    fun `nombre corto del modelo`() {
        assertEquals("Gemma 4 E2B", ModelNames.displayName("gemma-4-E2B-it.litertlm"))
        assertEquals("Gemma 3 1B", ModelNames.displayName("Gemma3-1B-IT_q4_ekv1280.litertlm"))
        assertEquals("Gemma 3n E4B", ModelNames.displayName("gemma-3n-E4B-it-int4.litertlm"))
        assertEquals("Modelo propio", ModelNames.displayName("qwen2.5-1.5b.litertlm"))
    }

    @Test
    fun `estado combinado de los dos motores`() {
        assertEquals(AssistantStatus.AVAILABLE, AssistantStatus.merge(AssistantStatus.UNAVAILABLE, AssistantStatus.AVAILABLE))
        assertEquals(AssistantStatus.AVAILABLE, AssistantStatus.merge(AssistantStatus.AVAILABLE, AssistantStatus.UNAVAILABLE))
        assertEquals(AssistantStatus.DOWNLOADABLE, AssistantStatus.merge(AssistantStatus.DOWNLOADABLE, AssistantStatus.UNAVAILABLE))
        assertEquals(AssistantStatus.UNAVAILABLE, AssistantStatus.merge(AssistantStatus.UNAVAILABLE, AssistantStatus.UNAVAILABLE))
    }
}
