package com.metrostgo.app.domain.model

import java.time.LocalDateTime

/** Tramo horario tarifario del Metro. */
enum class FareBlock(val label: String) {
    PUNTA("Horario punta"),
    VALLE("Horario valle"),
    BAJO("Horario bajo"),
}

/**
 * Perfil de pasajero. Tarifas vigentes desde el 22/23-feb-2026 según metro.cl.
 *
 * @property flatFareClp Tarifa única en todos los horarios para perfiles con rebaja; null si
 * depende del tramo horario (adulto).
 */
enum class FareProfile(val label: String, val detail: String, val flatFareClp: Int?) {
    ADULTO("Adulto", "Tarjeta bip! general", null),
    ESTUDIANTE_TNE("Estudiante TNE", "Educación media y superior", 260),
    ESCOLAR_BASICA("Escolar básica", "TNE de educación básica", 0),
    ADULTO_MAYOR_TAM("Adulto Mayor (TAM)", "Tarjeta Adulto Mayor, válida solo en Metro", 260),
    ADULTO_MAYOR_BIP("Adulto Mayor (bip!)", "bip! Adulto Mayor, permite viajes integrados", 390),
}

/**
 * Tarifa calculada para un viaje.
 *
 * @property block Tramo horario aplicado; null si el Metro está cerrado a esa hora.
 */
data class FareQuote(
    val profile: FareProfile,
    val block: FareBlock?,
    val amountClp: Int?,
    val at: LocalDateTime,
    val isOutsideOperatingHours: Boolean,
    val notes: List<String> = emptyList(),
)
