package com.metrostgo.app.domain.bip

/**
 * Utilidades del número de la tarjeta bip!
 *
 * El saldo se consulta por el **número impreso** en la tarjeta. Por NFC se puede leer el UID del
 * chip sin ninguna llave, pero no hay una fuente confiable de que el número impreso se derive del
 * UID, así que el UID solo se usa para reconocer una tarjeta ya guardada y para ofrecer candidatos
 * que el usuario pueda confirmar.
 */
object BipCardNumber {

    /** Rango de dígitos plausible para un número de bip! (evita consultas con basura). */
    private val LENGTH = 6..15

    private const val HEX = "0123456789ABCDEF"

    /** Deja solo los dígitos y valida el largo. Devuelve null si no parece un número de tarjeta. */
    fun normalize(raw: String): String? {
        val digits = buildString { for (c in raw) if (c in '0'..'9') append(c) }
        return digits.takeIf { it.length in LENGTH }
    }

    /** UID del chip en hexadecimal en mayúsculas (sin separadores). */
    fun uidToHex(uid: ByteArray): String = buildString(uid.size * 2) {
        for (b in uid) {
            val v = b.toInt() and 0xFF
            append(HEX[v ushr 4])
            append(HEX[v and 0x0F])
        }
    }

    /**
     * Interpretaciones decimales del UID (big-endian y little-endian) como posibles números
     * impresos, para ofrecerlas al usuario. Se descartan UID vacíos o de más de 8 bytes.
     */
    fun candidatesFromUid(uid: ByteArray): List<String> {
        if (uid.isEmpty() || uid.size > 8) return emptyList()
        var bigEndian = 0L
        for (b in uid) bigEndian = (bigEndian shl 8) or (b.toLong() and 0xFF)
        var littleEndian = 0L
        for (i in uid.indices.reversed()) littleEndian = (littleEndian shl 8) or (uid[i].toLong() and 0xFF)
        return listOf(bigEndian.toString(), littleEndian.toString())
            .filter { it.length in LENGTH }
            .distinct()
    }
}
