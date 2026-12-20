package com.metrostgo.app.data.bip

import com.metrostgo.app.domain.model.BipBalance
import com.metrostgo.app.domain.model.BipBalanceResult
import com.metrostgo.app.domain.repository.BipBalanceRepository
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Consulta el saldo en `api.xor.cl`, que a su vez lo lee del portal oficial de Metro
 * (cargatubip.metro.cl / RedBip). Devuelve un JSON simple con el saldo. El dato oficial puede
 * atrasarse uno a tres días respecto del uso real de la tarjeta.
 */
class HttpBipBalanceRepository @Inject constructor() : BipBalanceRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun fetchBalance(number: String): BipBalanceResult = withContext(Dispatchers.IO) {
        val connection = try {
            URI(BASE_URL + number).toURL().openConnection() as HttpURLConnection
        } catch (e: Exception) {
            return@withContext BipBalanceResult.Failure("No se pudo armar la consulta del saldo")
        }
        try {
            connection.connectTimeout = TIMEOUT_MILLIS
            connection.readTimeout = TIMEOUT_MILLIS
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json")
            when (val code = connection.responseCode) {
                in 200..299 -> {
                    val body = connection.inputStream.use { it.readAtMost(MAX_BYTES) }
                        ?: return@withContext BipBalanceResult.Failure("El servicio respondió algo demasiado grande")
                    parse(number, body.toString(Charsets.UTF_8))
                }
                HttpURLConnection.HTTP_NOT_FOUND ->
                    BipBalanceResult.Failure("No se encontró esa tarjeta. Revisa el número.")
                else -> {
                    val errorBody = runCatching {
                        connection.errorStream?.use { it.readAtMost(MAX_BYTES) }?.toString(Charsets.UTF_8)
                    }.getOrNull()
                    errorBody?.let { tryFailureFromBody(it) }
                        ?: BipBalanceResult.Failure("El servicio del saldo respondió $code")
                }
            }
        } catch (e: IOException) {
            BipBalanceResult.Failure("Sin conexión. Inténtalo de nuevo.", offline = true)
        } catch (e: SecurityException) {
            BipBalanceResult.Failure("La app no tiene permiso de red", offline = true)
        } finally {
            connection.disconnect()
        }
    }

    private fun parse(number: String, body: String): BipBalanceResult {
        val dto = runCatching { json.decodeFromString<BalanceDto>(body) }.getOrNull()
            ?: return BipBalanceResult.Failure("No se pudo leer la respuesta del servicio")
        return if (dto.statusCode == 0) {
            BipBalanceResult.Success(BipBalance(number = dto.id ?: number, balanceClp = dto.balance))
        } else {
            BipBalanceResult.Failure(dto.statusDescription ?: dto.error ?: "No se pudo consultar el saldo")
        }
    }

    /** Algunos errores (4xx) traen el detalle en un JSON igual al de éxito. */
    private fun tryFailureFromBody(body: String): BipBalanceResult? {
        val dto = runCatching { json.decodeFromString<BalanceDto>(body) }.getOrNull() ?: return null
        val message = dto.statusDescription ?: dto.error ?: return null
        return BipBalanceResult.Failure(message)
    }

    /** Lee hasta [limit] bytes; null si hay más. */
    private fun InputStream.readAtMost(limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(8 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) return out.toByteArray()
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
    }

    @Serializable
    private data class BalanceDto(
        val id: String? = null,
        @SerialName("status_code") val statusCode: Int = -1,
        @SerialName("status_description") val statusDescription: String? = null,
        val balance: Int = 0,
        val error: String? = null,
    )

    private companion object {
        const val BASE_URL = "https://api.xor.cl/red/balance/"
        const val TIMEOUT_MILLIS = 12_000
        const val MAX_BYTES = 64 * 1024
    }
}
