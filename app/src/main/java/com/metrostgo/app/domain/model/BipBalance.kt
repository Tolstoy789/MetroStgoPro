package com.metrostgo.app.domain.model

/** Saldo consultado de una tarjeta bip! */
data class BipBalance(
    /** Número de la tarjeta tal como lo devolvió el servicio. */
    val number: String,
    /** Saldo en pesos chilenos. Puede ser negativo (tarjeta en deuda por el torniquete). */
    val balanceClp: Int,
)

/** Resultado de consultar el saldo en el servicio oficial. */
sealed interface BipBalanceResult {
    data class Success(val balance: BipBalance) : BipBalanceResult

    /**
     * @property message explicación para mostrar al usuario.
     * @property offline true si no hubo conexión (vale la pena reintentar); false si el servicio
     * respondió con un error.
     */
    data class Failure(val message: String, val offline: Boolean = false) : BipBalanceResult
}
