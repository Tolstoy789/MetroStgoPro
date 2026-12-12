package com.metrostgo.app.data.pack

import java.io.File
import java.io.IOException
import java.io.StringReader
import java.io.StringWriter
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties

/**
 * Estado de la última revisión.
 *
 * @property etag ETag del último paquete publicado que se revisó (aplicado o descartado por no ser
 * más nuevo).
 * @property etagVersion Versión de ese paquete: el ETag solo se envía si los datos en uso son al
 * menos así de nuevos, para no quedar pegado con un "sin cambios" si se perdió el archivo.
 */
data class PackMeta(
    val etag: String? = null,
    val etagVersion: Long? = null,
    val lastCheckedAtMillis: Long? = null,
)

/** Guarda el paquete descargado y su estado en una carpeta privada de la app. */
class DataPackStore(private val directory: File) {

    private val packFile = File(directory, PACK_FILE)
    private val metaFile = File(directory, META_FILE)

    fun readPack(): String? = readOrNull(packFile)

    @Throws(IOException::class)
    fun writePack(text: String) = writeAtomically(packFile, text)

    fun deletePack() {
        packFile.delete()
    }

    fun readMeta(): PackMeta {
        val text = readOrNull(metaFile) ?: return PackMeta()
        val props = Properties().apply { runCatching { load(StringReader(text)) } }
        return PackMeta(
            etag = props.getProperty(KEY_ETAG)?.takeIf { it.isNotBlank() },
            etagVersion = props.getProperty(KEY_ETAG_VERSION)?.toLongOrNull(),
            lastCheckedAtMillis = props.getProperty(KEY_LAST_CHECKED)?.toLongOrNull(),
        )
    }

    @Throws(IOException::class)
    fun writeMeta(meta: PackMeta) {
        val props = Properties()
        meta.etag?.let { props.setProperty(KEY_ETAG, it) }
        meta.etagVersion?.let { props.setProperty(KEY_ETAG_VERSION, it.toString()) }
        meta.lastCheckedAtMillis?.let { props.setProperty(KEY_LAST_CHECKED, it.toString()) }
        val text = StringWriter().also { props.store(it, null) }.toString()
        writeAtomically(metaFile, text)
    }

    private fun readOrNull(file: File): String? =
        if (file.isFile) runCatching { file.readText(Charsets.UTF_8) }.getOrNull() else null

    /** Escribe en un temporal y lo renombra: un corte a mitad de escritura no deja un archivo a medias. */
    private fun writeAtomically(target: File, text: String) {
        if (!directory.isDirectory && !directory.mkdirs()) throw IOException("No se pudo crear $directory")
        val temp = File(directory, "${target.name}.tmp")
        temp.writeText(text, Charsets.UTF_8)
        try {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (e: AtomicMoveNotSupportedException) {
            Files.move(temp.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    private companion object {
        const val PACK_FILE = "metro-pack.json"
        const val META_FILE = "metro-pack.meta"
        const val KEY_ETAG = "etag"
        const val KEY_ETAG_VERSION = "etagVersion"
        const val KEY_LAST_CHECKED = "lastCheckedAtMillis"
    }
}
