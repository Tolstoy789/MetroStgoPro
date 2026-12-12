package com.metrostgo.app.data.pack

import com.metrostgo.app.domain.model.MetroDataSet
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class DataPackCodecTest {

    private val bundled = BundledData.dataSet

    @Test
    fun `ida y vuelta conserva todos los datos`() {
        val decoded = DataPackCodec.decode(DataPackCodec.encode(bundled), MetroDataSet.Source.BUNDLED)
        assertEquals(bundled.lines, decoded.lines)
        assertEquals(bundled.stations, decoded.stations)
        assertEquals(bundled.holidays, decoded.holidays)
        assertEquals(bundled.fares, decoded.fares)
        assertEquals(bundled, decoded)
    }

    /**
     * `data/metro-pack.json` es lo que descarga la app. Con `./gradlew :app:testDebugUnitTest -PwritePack`
     * (propiedad `metro.pack.write`) se regenera desde los catálogos.
     */
    @Test
    fun `el paquete publicado es valido y no queda atras de los datos embebidos`() {
        val file = publishedPackFile()
        if (System.getProperty("metro.pack.write") == "true") {
            file.parentFile.mkdirs()
            file.writeText(DataPackCodec.encode(bundled, PUBLISHED_NOTE))
        }
        assertTrue("No existe ${file.path}: genéralo (ver README)", file.isFile)
        val published = DataPackCodec.decode(file.readText())
        assertTrue(
            "data/metro-pack.json (${published.version}) es más antiguo que BundledData (${bundled.version}): regenéralo",
            published.version >= bundled.version,
        )
        if (published.version == bundled.version) {
            assertEquals(
                "Misma versión pero datos distintos: sube la versión o regenera el paquete",
                bundled,
                published.copy(source = MetroDataSet.Source.BUNDLED),
            )
        }
    }

    @Test
    fun `acepta campos nuevos que esta version no conoce`() {
        val text = edit { it["campoFuturo"] = JsonPrimitive("x") }
        assertEquals(bundled.version, DataPackCodec.decode(text).version)
    }

    @Test
    fun `rechaza formato mas nuevo`() = assertRejected(edit { it["schemaVersion"] = JsonPrimitive(DataPackCodec.SCHEMA_VERSION + 1) })

    @Test
    fun `rechaza JSON roto`() = assertRejected(DataPackCodec.encode(bundled).dropLast(10))

    @Test
    fun `rechaza version no positiva`() = assertRejected(edit { it["dataVersion"] = JsonPrimitive(0) })

    @Test
    fun `rechaza linea con estacion desconocida`() = assertRejected(
        editLine(0) { it["stations"] = JsonArray(it.getValue("stations").jsonArray + JsonPrimitive("no-existe")) },
    )

    @Test
    fun `rechaza linea desconocida`() = assertRejected(editLine(0) { it["id"] = JsonPrimitive("L99") })

    @Test
    fun `rechaza color invalido`() = assertRejected(editLine(0) { it["color"] = JsonPrimitive("#XYZ") })

    @Test
    fun `rechaza estacion que declara una linea que no la incluye`() = assertRejected(
        editStation("baquedano") { it["lines"] = JsonArray(listOf("L1", "L5", "L2").map(::JsonPrimitive)) },
    )

    @Test
    fun `rechaza Ruta Expresa en una linea sin expresa`() = assertRejected(
        editStation("baquedano") { it["express"] = JsonObject(mapOf("L1" to JsonPrimitive("ROJA"))) },
    )

    @Test
    fun `rechaza coordenadas fuera de rango`() = assertRejected(editStation("baquedano") { it["lat"] = JsonPrimitive(123.0) })

    @Test
    fun `rechaza tarifas incompletas o negativas`() {
        assertRejected(editFares { it["adult"] = JsonObject(mapOf("PUNTA" to JsonPrimitive(895), "VALLE" to JsonPrimitive(815))) })
        assertRejected(
            editFares {
                it["adult"] = JsonObject(mapOf("PUNTA" to JsonPrimitive(895), "VALLE" to JsonPrimitive(815), "BAJO" to JsonPrimitive(-1)))
            },
        )
    }

    @Test
    fun `rechaza feriado con fecha invalida`() = assertRejected(
        edit {
            val first = it.getValue("holidays").jsonArray.first().jsonObject.toMutableMap()
            first["date"] = JsonPrimitive("2027-02-30")
            it["holidays"] = JsonArray(listOf(JsonObject(first)) + it.getValue("holidays").jsonArray.drop(1))
        },
    )

    private fun assertRejected(text: String) {
        try {
            DataPackCodec.decode(text)
            fail("El paquete debió rechazarse")
        } catch (e: InvalidDataPackException) {
            assertTrue(e.message.orEmpty().isNotBlank())
        }
    }

    private fun edit(change: (MutableMap<String, JsonElement>) -> Unit): String {
        val root = Json.parseToJsonElement(DataPackCodec.encode(bundled)).jsonObject.toMutableMap()
        change(root)
        return JsonObject(root).toString()
    }

    private fun editLine(index: Int, change: (MutableMap<String, JsonElement>) -> Unit) = edit { root ->
        val lines = root.getValue("lines").jsonArray.toMutableList()
        lines[index] = JsonObject(lines[index].jsonObject.toMutableMap().also(change))
        root["lines"] = JsonArray(lines)
    }

    private fun editStation(id: String, change: (MutableMap<String, JsonElement>) -> Unit) = edit { root ->
        val stations = root.getValue("stations").jsonArray.map { element ->
            val station = element.jsonObject
            if (station.getValue("id").jsonPrimitive.content == id) JsonObject(station.toMutableMap().also(change)) else station
        }
        root["stations"] = JsonArray(stations)
    }

    private fun editFares(change: (MutableMap<String, JsonElement>) -> Unit) = edit { root ->
        root["fares"] = JsonObject(root.getValue("fares").jsonObject.toMutableMap().also(change))
    }

    companion object {
        const val PUBLISHED_NOTE =
            "Datos de la red que descarga MetroStgo Pro. Generado desde los catálogos de la app; " +
                "para publicar un cambio, edita este archivo, sube dataVersion (aaaammddnn) y súbelo a main."

        /** `metro.pack.path` si se definió; si no, `data/metro-pack.json` subiendo desde la carpeta actual. */
        fun publishedPackFile(): File {
            System.getProperty("metro.pack.path")?.let { return File(it) }
            var dir: File? = File(System.getProperty("user.dir")).absoluteFile
            while (dir != null) {
                val candidate = File(dir, "data/metro-pack.json")
                if (candidate.isFile || File(dir, "settings.gradle.kts").isFile) return candidate
                dir = dir.parentFile
            }
            return File("data/metro-pack.json")
        }
    }
}
