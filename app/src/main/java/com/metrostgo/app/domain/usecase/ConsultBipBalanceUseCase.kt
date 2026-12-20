package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.bip.BipCardNumber
import com.metrostgo.app.domain.model.BipBalanceResult
import com.metrostgo.app.domain.repository.BipBalanceRepository
import javax.inject.Inject

/** Valida el número y consulta el saldo de la tarjeta bip! en el servicio oficial. */
class ConsultBipBalanceUseCase @Inject constructor(
    private val repository: BipBalanceRepository,
) {
    suspend operator fun invoke(number: String): BipBalanceResult {
        val normalized = BipCardNumber.normalize(number)
            ?: return BipBalanceResult.Failure("El número de la tarjeta no es válido")
        return repository.fetchBalance(normalized)
    }
}
