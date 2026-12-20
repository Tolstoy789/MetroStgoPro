package com.metrostgo.app.domain.repository

import com.metrostgo.app.domain.model.BipCard
import kotlinx.coroutines.flow.Flow

/** Guarda las tarjetas bip! que el usuario quiere tener a mano. */
interface BipCardsRepository {
    val cards: Flow<List<BipCard>>

    /** Agrega la tarjeta o actualiza la que tenga el mismo número. */
    suspend fun save(card: BipCard)

    suspend fun remove(number: String)
}
