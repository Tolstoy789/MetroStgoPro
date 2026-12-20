package com.metrostgo.app.di

import com.metrostgo.app.alert.AlightingAlertController
import com.metrostgo.app.data.bip.DataStoreBipCardsRepository
import com.metrostgo.app.data.bip.HttpBipBalanceRepository
import com.metrostgo.app.data.local.DataStoreUserPreferencesRepository
import com.metrostgo.app.data.local.RoomBestCarRepository
import com.metrostgo.app.data.local.RoomFavoritesRepository
import com.metrostgo.app.data.location.FusedLocationRepository
import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.data.repository.PackStationInfoRepository
import com.metrostgo.app.domain.repository.AlightingAlertScheduler
import com.metrostgo.app.domain.repository.BestCarRepository
import com.metrostgo.app.domain.repository.BipBalanceRepository
import com.metrostgo.app.domain.repository.BipCardsRepository
import com.metrostgo.app.domain.repository.FavoritesRepository
import com.metrostgo.app.domain.repository.HolidayCalendar
import com.metrostgo.app.domain.repository.LocationRepository
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.NearestStationPublisher
import com.metrostgo.app.domain.repository.RouteShortcuts
import com.metrostgo.app.domain.repository.StationInfoRepository
import com.metrostgo.app.domain.repository.UserPreferencesRepository
import com.metrostgo.app.quickaccess.AndroidRouteShortcuts
import com.metrostgo.app.quickaccess.WidgetNearestStationPublisher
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
    abstract fun bindMetroNetworkRepository(impl: PackMetroNetworkRepository): MetroNetworkRepository

    @Binds
    @Singleton
    abstract fun bindStationInfoRepository(impl: PackStationInfoRepository): StationInfoRepository

    @Binds
    @Singleton
    abstract fun bindFavoritesRepository(impl: RoomFavoritesRepository): FavoritesRepository

    @Binds
    @Singleton
    abstract fun bindBestCarRepository(impl: RoomBestCarRepository): BestCarRepository

    @Binds
    @Singleton
    abstract fun bindUserPreferencesRepository(impl: DataStoreUserPreferencesRepository): UserPreferencesRepository

    @Binds
    @Singleton
    abstract fun bindLocationRepository(impl: FusedLocationRepository): LocationRepository

    @Binds
    @Singleton
    abstract fun bindHolidayCalendar(impl: PackHolidayCalendar): HolidayCalendar

    @Binds
    @Singleton
    abstract fun bindRouteShortcuts(impl: AndroidRouteShortcuts): RouteShortcuts

    @Binds
    @Singleton
    abstract fun bindNearestStationPublisher(impl: WidgetNearestStationPublisher): NearestStationPublisher

    @Binds
    @Singleton
    abstract fun bindAlightingAlertScheduler(impl: AlightingAlertController): AlightingAlertScheduler

    @Binds
    @Singleton
    abstract fun bindBipBalanceRepository(impl: HttpBipBalanceRepository): BipBalanceRepository

    @Binds
    @Singleton
    abstract fun bindBipCardsRepository(impl: DataStoreBipCardsRepository): BipCardsRepository
}
