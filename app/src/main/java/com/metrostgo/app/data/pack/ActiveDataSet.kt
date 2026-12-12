package com.metrostgo.app.data.pack

import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.repository.DataUpdateResult
import com.metrostgo.app.domain.repository.DataUpdateStatus
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.repository.MetroDataUpdates
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Elige los datos de la red con los que trabaja la app y busca versiones nuevas.
 *
 * Al partir usa el paquete guardado si es válido y más nuevo que el embebido; si no, el embebido
 * (también después de actualizar la app, cuando el APK trae datos más nuevos). Un paquete
 * descargado se valida entero antes de guardarlo y se aplica de inmediato. Cualquier falla
 * (sin conexión, archivo dañado, paquete inválido) deja los datos que ya se usaban.
 */
class ActiveDataSet(
    private val bundled: MetroDataSet,
    private val store: DataPackStore,
    private val source: PackSource,
    private val clock: () -> Long = System::currentTimeMillis,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val checkIntervalMillis: Long = DEFAULT_CHECK_INTERVAL_MILLIS,
) : MetroDataProvider, MetroDataUpdates {

    private val state = MutableStateFlow(loadInitial())
    override val dataSet: StateFlow<MetroDataSet> = state.asStateFlow()

    private val statusState = MutableStateFlow(DataUpdateStatus(lastCheckedAtMillis = store.readMeta().lastCheckedAtMillis))
    override val status: StateFlow<DataUpdateStatus> = statusState.asStateFlow()

    private val mutex = Mutex()

    private fun loadInitial(): MetroDataSet {
        val text = store.readPack() ?: return bundled
        val stored = try {
            DataPackCodec.decode(text)
        } catch (e: InvalidDataPackException) {
            // Archivo dañado o de un formato que esta versión ya no entiende: se descarta.
            store.deletePack()
            return bundled
        }
        return if (stored.version > bundled.version) stored else bundled
    }

    override suspend fun checkForUpdate(force: Boolean): DataUpdateResult = mutex.withLock {
        val now = clock()
        val last = store.readMeta().lastCheckedAtMillis
        if (!force && last != null && now - last in 0L until checkIntervalMillis) return@withLock DataUpdateResult.NotDue

        statusState.update { it.copy(isChecking = true) }
        val result = try {
            withContext(ioDispatcher) { fetchAndApply(now) }
        } catch (e: IOException) {
            DataUpdateResult.Failed("No se pudieron guardar los datos")
        }
        statusState.value = DataUpdateStatus(
            lastCheckedAtMillis = store.readMeta().lastCheckedAtMillis,
            lastResult = result,
            isChecking = false,
        )
        result
    }

    private fun fetchAndApply(now: Long): DataUpdateResult {
        val meta = store.readMeta()
        val current = state.value
        val etag = meta.etag?.takeIf { meta.etagVersion != null && meta.etagVersion <= current.version }

        return when (val fetched = source.fetch(etag)) {
            is PackFetch.Failure -> {
                if (fetched.answered) store.writeMeta(meta.copy(lastCheckedAtMillis = now))
                DataUpdateResult.Failed(fetched.message)
            }

            PackFetch.NotModified -> {
                store.writeMeta(meta.copy(lastCheckedAtMillis = now))
                DataUpdateResult.UpToDate
            }

            is PackFetch.Content -> {
                val published = try {
                    DataPackCodec.decode(fetched.text)
                } catch (e: InvalidDataPackException) {
                    store.writeMeta(PackMeta(lastCheckedAtMillis = now))
                    return DataUpdateResult.Failed("Los datos publicados no pasaron la validación: ${e.message}")
                }
                val tagged = PackMeta(etag = fetched.etag, etagVersion = published.version, lastCheckedAtMillis = now)
                if (published.version <= current.version) {
                    store.writeMeta(tagged)
                    return DataUpdateResult.UpToDate
                }
                store.writePack(fetched.text)
                store.writeMeta(tagged)
                state.value = published
                DataUpdateResult.Updated(published.version)
            }
        }
    }

    companion object {
        /** Sin forzar, se revisa a lo más una vez al día. */
        const val DEFAULT_CHECK_INTERVAL_MILLIS: Long = 24L * 60 * 60 * 1000
    }
}
