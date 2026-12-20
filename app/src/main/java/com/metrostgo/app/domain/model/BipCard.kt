package com.metrostgo.app.domain.model

/**
 * Una tarjeta bip! que el usuario guardó para consultar su saldo rápido.
 *
 * @property number número impreso de la tarjeta, solo dígitos (el que se consulta en RedBip).
 * @property uid identificador leído por NFC en hexadecimal; sirve para reconocer la misma tarjeta
 * al reacercarla y consultar su saldo sin tipear. Puede faltar si la tarjeta se agregó a mano.
 * @property alias nombre que le puso el usuario (ej: "Mía", "Trabajo").
 * @property lastBalanceClp último saldo consultado, en pesos; null si nunca se consultó.
 * @property lastCheckedEpochMillis cuándo se consultó ese saldo (epoch ms); null si nunca.
 */
data class BipCard(
    val number: String,
    val uid: String? = null,
    val alias: String? = null,
    val lastBalanceClp: Int? = null,
    val lastCheckedEpochMillis: Long? = null,
)
