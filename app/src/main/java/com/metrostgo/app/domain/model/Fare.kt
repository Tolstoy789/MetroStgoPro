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
 * Montos vigentes. [adult] depende del tramo horario; [flat] es la tarifa única de los perfiles
 * con rebaja. Si a [flat] le falta un perfil se usa [FareProfile.flatFareClp].
 */
data class FareTable(
    val adult: Map<FareBlock, Int>,
    val flat: Map<FareProfile, Int> = emptyMap(),
) {
    init {
        require(FareBlock.entries.all { it in adult }) { "Falta la tarifa adulto de algún tramo horario" }
        require((adult.values + flat.values).all { it >= 0 }) { "Las tarifas no pueden ser negativas" }
    }

    fun amount(profile: FareProfile, block: FareBlock): Int =
        flat[profile] ?: profile.flatFareClp ?: adult.getValue(block)

    companion object {
        /** Tarifas desde el 22-feb-2026 (metro.cl). */
        val DEFAULT = FareTable(
            adult = mapOf(FareBlock.PUNTA to 895, FareBlock.VALLE to 815, FareBlock.BAJO to 735),
            flat = FareProfile.entries.mapNotNull { profile -> profile.flatFareClp?.let { profile to it } }.toMap(),
        )
    }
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
