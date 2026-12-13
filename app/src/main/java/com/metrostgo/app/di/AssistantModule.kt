package com.metrostgo.app.di

import com.metrostgo.app.data.ai.GeminiNanoAssistant
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantModule {

    @Binds
    @Singleton
    abstract fun bindOnDeviceAssistant(impl: GeminiNanoAssistant): OnDeviceAssistant
}
