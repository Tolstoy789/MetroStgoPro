package com.metrostgo.app.di

import com.metrostgo.app.data.repository.StaticMetroNetworkRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {

    @Binds
    @Singleton
    abstract fun bindMetroNetworkRepository(impl: StaticMetroNetworkRepository): MetroNetworkRepository
}
