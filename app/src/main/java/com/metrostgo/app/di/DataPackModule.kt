package com.metrostgo.app.di

import android.content.Context
import com.metrostgo.app.data.pack.ActiveDataSet
import com.metrostgo.app.data.pack.BundledData
import com.metrostgo.app.data.pack.DataPackStore
import com.metrostgo.app.data.pack.HttpPackSource
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.MetroDataUpdates
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DataPackModule {

    /** Paquete publicado en la rama main del repositorio (público): se actualiza con un commit. */
    private const val PACK_URL = "https://raw.githubusercontent.com/Tolstoy789/MetroStgoPro/main/data/metro-pack.json"

    @Provides
    @Singleton
    fun provideActiveDataSet(@ApplicationContext context: Context): ActiveDataSet =
        ActiveDataSet(
            bundled = BundledData.dataSet,
            store = DataPackStore(File(context.filesDir, "datapack")),
            source = HttpPackSource(PACK_URL),
        )

    @Provides
    fun provideMetroDataProvider(active: ActiveDataSet): MetroDataProvider = active

    @Provides
    fun provideMetroDataUpdates(active: ActiveDataSet): MetroDataUpdates = active
}
