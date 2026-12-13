package com.metrostgo.app.di

import com.metrostgo.app.data.ai.CombinedAssistant
import com.metrostgo.app.data.ai.GeminiNanoAssistant
import com.metrostgo.app.data.ai.LiteRtGemmaAssistant
import com.metrostgo.app.domain.repository.LocalModelStore
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantModule {

    /** El que usa la app para interpretar preguntas: Gemini Nano o, si no, Gemma. */
    @Binds
    @Singleton
    abstract fun bindOnDeviceAssistant(impl: CombinedAssistant): OnDeviceAssistant

    /** Solo Gemini Nano, para mostrar su estado en Ajustes. */
    @Binds
    @Singleton
    @Named(GEMINI_NANO)
    abstract fun bindGeminiNano(impl: GeminiNanoAssistant): OnDeviceAssistant

    @Binds
    @Singleton
    abstract fun bindLocalModelStore(impl: LiteRtGemmaAssistant): LocalModelStore

    companion object {
        const val GEMINI_NANO = "geminiNano"
    }
}
