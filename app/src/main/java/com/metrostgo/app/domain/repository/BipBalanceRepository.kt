package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.BipBalanceResult

/** Consulta el saldo de una tarjeta bip! en el servicio oficial (por número de tarjeta). */
fun interface BipBalanceRepository {
    /** @param number número de la tarjeta, ya normalizado (solo dígitos). */
    suspend fun fetchBalance(number: String): BipBalanceResult
}
