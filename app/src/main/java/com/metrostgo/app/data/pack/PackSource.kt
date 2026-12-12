package com.metrostgo.app.data.pack

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI

/** Respuesta al pedir el paquete publicado. */
sealed interface PackFetch {
    data class Content(val text: String, val etag: String?) : PackFetch

    /** El paquete no cambió desde el ETag enviado. */
    data object NotModified : PackFetch

    /**
     * @property answered true si el servidor respondió (con un error); false si no hubo conexión.
     * Solo en el primer caso se cuenta como revisado, así sin señal se vuelve a intentar al abrir la app.
     */
    data class Failure(val message: String, val answered: Boolean) : PackFetch
}

/** Origen del paquete publicado. Bloqueante: llamarlo fuera del hilo principal. */
fun interface PackSource {
    fun fetch(etag: String?): PackFetch
}

/** Descarga el paquete por HTTPS con `If-None-Match`, así sin cambios no se baja de nuevo. */
class HttpPackSource(
    private val url: String,
    private val timeoutMillis: Int = 10_000,
    private val maxBytes: Int = DataPackCodec.MAX_CHARS,
) : PackSource {

    override fun fetch(etag: String?): PackFetch {
        val connection = try {
            URI(url).toURL().openConnection() as HttpURLConnection
        } catch (e: Exception) {
            return PackFetch.Failure("Dirección de datos inválida", answered = false)
        }
        return try {
            connection.connectTimeout = timeoutMillis
            connection.readTimeout = timeoutMillis
            connection.useCaches = false
            connection.setRequestProperty("Accept", "application/json, text/plain")
            if (etag != null) connection.setRequestProperty("If-None-Match", etag)
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val bytes = connection.inputStream.use { it.readAtMost(maxBytes) }
                        ?: return PackFetch.Failure("El paquete publicado es demasiado grande", answered = true)
                    PackFetch.Content(bytes.toString(Charsets.UTF_8), connection.getHeaderField("ETag"))
                }
                HttpURLConnection.HTTP_NOT_MODIFIED -> PackFetch.NotModified
                HttpURLConnection.HTTP_NOT_FOUND -> PackFetch.Failure("Todavía no hay datos publicados", answered = true)
                else -> PackFetch.Failure("El servidor respondió $code", answered = true)
            }
        } catch (e: IOException) {
            PackFetch.Failure("Sin conexión", answered = false)
        } catch (e: SecurityException) {
            PackFetch.Failure("Sin permiso de red", answered = false)
        } finally {
            connection.disconnect()
        }
    }

    /** Lee hasta [limit] bytes; null si hay más. */
    private fun InputStream.readAtMost(limit: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = read(buffer)
            if (read < 0) return out.toByteArray()
            if (out.size() + read > limit) return null
            out.write(buffer, 0, read)
        }
    }
}
