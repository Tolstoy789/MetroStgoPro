package com.metrostgo.app.data.pack

import com.metrostgo.app.data.repository.PackHolidayCalendar
import com.metrostgo.app.data.repository.PackMetroNetworkRepository
import com.metrostgo.app.domain.model.FareBlock
import com.metrostgo.app.domain.model.FareProfile
import com.metrostgo.app.domain.model.MetroDataSet
import com.metrostgo.app.domain.repository.DataUpdateResult
import com.metrostgo.app.domain.repository.MetroDataProvider
import com.metrostgo.app.domain.usecase.CalculateFareUseCase
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ActiveDataSetTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val bundled = BundledData.dataSet
    private var now = 1_000_000_000L

    private class FakeSource(var response: PackFetch) : PackSource {
        val sentEtags = mutableListOf<String?>()
        override fun fetch(etag: String?): PackFetch {
            sentEtags += etag
            return response
        }
    }

    private fun dataSet(dir: File, source: PackSource) =
        ActiveDataSet(bundled, DataPackStore(dir), source, clock = { now }, ioDispatcher = Dispatchers.Unconfined)

    /** Paquete más nuevo con tarifa baja distinta, para notar cuándo se usa. */
    private fun newerPack(version: Long = bundled.version + 1, lowFare: Int = 700): String =
        DataPackCodec.encode(
            bundled.copy(version = version, fares = bundled.fares.copy(adult = bundled.fares.adult + (FareBlock.BAJO to lowFare))),
        )

    @Test
    fun `sin paquete guardado usa los datos embebidos`() {
        val data = dataSet(temp.newFolder(), FakeSource(PackFetch.NotModified))
        assertEquals(bundled, data.dataSet.value)
    }

    @Test
    fun `aplica y guarda un paquete mas nuevo`() = runTest {
        val dir = temp.newFolder()
        val data = dataSet(dir, FakeSource(PackFetch.Content(newerPack(), "\"e1\"")))

        assertEquals(DataUpdateResult.Updated(bundled.version + 1), data.checkForUpdate())
        assertEquals(MetroDataSet.Source.DOWNLOADED, data.dataSet.value.source)
        assertEquals(700, data.dataSet.value.fares.adult[FareBlock.BAJO])

        // Al volver a abrir la app se usa el paquete guardado, aunque no haya conexión.
        val reopened = dataSet(dir, FakeSource(PackFetch.Failure("Sin conexión", answered = false)))
        assertEquals(bundled.version + 1, reopened.dataSet.value.version)
        assertEquals(now, reopened.status.value.lastCheckedAtMillis)
    }

    @Test
    fun `ignora un paquete igual o mas antiguo`() = runTest {
        val dir = temp.newFolder()
        val data = dataSet(dir, FakeSource(PackFetch.Content(DataPackCodec.encode(bundled), "\"e0\"")))
        assertEquals(DataUpdateResult.UpToDate, data.checkForUpdate())
        assertEquals(bundled, data.dataSet.value)
        assertNull(DataPackStore(dir).readPack())
    }

    @Test
    fun `un paquete invalido no reemplaza los datos`() = runTest {
        val data = dataSet(temp.newFolder(), FakeSource(PackFetch.Content("{\"schemaVersion\":1}", "\"x\"")))
        val result = data.checkForUpdate()
        assertTrue(result is DataUpdateResult.Failed)
        assertEquals(bundled, data.dataSet.value)
        assertEquals(result, data.status.value.lastResult)
    }

    @Test
    fun `revisa a lo mas una vez al dia salvo que se fuerce`() = runTest {
        val source = FakeSource(PackFetch.NotModified)
        val data = dataSet(temp.newFolder(), source)

        assertEquals(DataUpdateResult.UpToDate, data.checkForUpdate())
        now += 60 * 60 * 1000L
        assertEquals(DataUpdateResult.NotDue, data.checkForUpdate())
        assertEquals(1, source.sentEtags.size)

        assertEquals(DataUpdateResult.UpToDate, data.checkForUpdate(force = true))
        now += ActiveDataSet.DEFAULT_CHECK_INTERVAL_MILLIS
        assertEquals(DataUpdateResult.UpToDate, data.checkForUpdate())
        assertEquals(3, source.sentEtags.size)
    }

    @Test
    fun `sin conexion vuelve a intentar en la siguiente revision`() = runTest {
        val source = FakeSource(PackFetch.Failure("Sin conexión", answered = false))
        val data = dataSet(temp.newFolder(), source)
        assertTrue(data.checkForUpdate() is DataUpdateResult.Failed)
        assertNull(data.status.value.lastCheckedAtMillis)

        source.response = PackFetch.Content(newerPack(), "\"e1\"")
        assertEquals(DataUpdateResult.Updated(bundled.version + 1), data.checkForUpdate())
    }

    @Test
    fun `envia el ETag solo si los datos en uso son al menos tan nuevos`() = runTest {
        val dir = temp.newFolder()
        val source = FakeSource(PackFetch.Content(newerPack(), "\"e1\""))
        val data = dataSet(dir, source)
        data.checkForUpdate()

        source.response = PackFetch.NotModified
        assertEquals(DataUpdateResult.UpToDate, data.checkForUpdate(force = true))
        assertEquals(listOf(null, "\"e1\""), source.sentEtags)

        // Si se pierde el archivo guardado, se vuelve a descargar en vez de aceptar "sin cambios".
        DataPackStore(dir).deletePack()
        val reopenedSource = FakeSource(PackFetch.Content(newerPack(), "\"e1\""))
        val reopened = dataSet(dir, reopenedSource)
        assertEquals(bundled, reopened.dataSet.value)
        assertEquals(DataUpdateResult.Updated(bundled.version + 1), reopened.checkForUpdate(force = true))
        assertEquals(listOf<String?>(null), reopenedSource.sentEtags)
    }

    @Test
    fun `un archivo guardado danado se descarta`() {
        val dir = temp.newFolder()
        DataPackStore(dir).writePack("{ no es json")
        val data = dataSet(dir, FakeSource(PackFetch.NotModified))
        assertEquals(bundled, data.dataSet.value)
        assertNull(DataPackStore(dir).readPack())
    }

    @Test
    fun `datos embebidos mas nuevos ganan al paquete guardado`() {
        val dir = temp.newFolder()
        DataPackStore(dir).writePack(newerPack(version = bundled.version - 1))
        assertEquals(bundled, dataSet(dir, FakeSource(PackFetch.NotModified)).dataSet.value)
    }

    @Test
    fun `repositorio feriados y tarifas usan los datos nuevos al instante`() = runTest {
        val newHoliday = LocalDate.of(2027, 12, 31)
        val updated = bundled.copy(
            version = bundled.version + 1,
            holidays = bundled.holidays + (newHoliday to "Feriado de prueba"),
            stations = bundled.stations.map { if (it.id == "baquedano") it.copy(name = "Baquedano (prueba)") else it },
            fares = bundled.fares.copy(adult = bundled.fares.adult + (FareBlock.BAJO to 700)),
        )
        val provider = object : MetroDataProvider {
            val state = MutableStateFlow(bundled)
            override val dataSet: StateFlow<MetroDataSet> get() = state
        }
        val repository = PackMetroNetworkRepository(provider)
        val calendar = PackHolidayCalendar(provider)
        val fares = CalculateFareUseCase(calendar, provider)
        val lowHour = LocalDateTime.of(2027, 3, 3, 6, 30) // miércoles, horario bajo

        assertEquals("Baquedano", repository.getStation("baquedano")?.name)
        assertEquals(735, fares(FareProfile.ADULTO, lowHour).amountClp)
        assertNull(calendar.holidayName(newHoliday))

        provider.state.value = updated
        assertEquals("Baquedano (prueba)", repository.getStation("baquedano")?.name)
        assertTrue(repository.searchStations("prueba").any { it.id == "baquedano" })
        assertEquals(700, fares(FareProfile.ADULTO, lowHour).amountClp)
        assertEquals("Feriado de prueba", calendar.holidayName(newHoliday))
    }
}
