package com.metrostgo.app.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.metrostgo.app.data.local.BestCarTipsDao
import com.metrostgo.app.data.local.FavoritesDao
import com.metrostgo.app.data.local.MetroDatabase
import com.metrostgo.app.data.local.RecentRoutesDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object StorageModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MetroDatabase =
        Room.databaseBuilder(context, MetroDatabase::class.java, MetroDatabase.NAME).build()

    @Provides
    fun provideFavoritesDao(db: MetroDatabase): FavoritesDao = db.favoritesDao()

    @Provides
    fun provideRecentRoutesDao(db: MetroDatabase): RecentRoutesDao = db.recentRoutesDao()

    @Provides
    fun provideBestCarTipsDao(db: MetroDatabase): BestCarTipsDao = db.bestCarTipsDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
        PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("user_preferences") }

    @Provides
    @Singleton
    fun provideFusedLocationClient(@ApplicationContext context: Context): FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context)
}
