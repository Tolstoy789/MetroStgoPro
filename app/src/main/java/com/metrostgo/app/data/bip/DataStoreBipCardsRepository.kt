package com.metrostgo.app.data.bip

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.metrostgo.app.domain.model.BipCard
import com.metrostgo.app.domain.repository.BipCardsRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Guarda las tarjetas bip! en DataStore como una lista JSON. */
@Singleton
class DataStoreBipCardsRepository @Inject constructor(
    private val dataStore: DataStore<Preferences>,
) : BipCardsRepository {

    private val json = Json { ignoreUnknownKeys = true }

    override val cards: Flow<List<BipCard>> = dataStore.data
        .catch { error -> if (error is IOException) emit(emptyPreferences()) else throw error }
        .map { prefs -> decode(prefs[KEY]) }

    override suspend fun save(card: BipCard) {
        val number = card.number.ifBlank { return }
        dataStore.edit { prefs ->
            val current = decode(prefs[KEY])
            val merged = buildList {
                var replaced = false
                for (existing in current) {
                    if (existing.number == number) {
                        add(card.copy(uid = card.uid ?: existing.uid))
                        replaced = true
                    } else {
                        add(existing)
                    }
                }
                if (!replaced) add(card)
            }
            prefs[KEY] = encode(merged)
        }
    }

    override suspend fun remove(number: String) {
        dataStore.edit { prefs ->
            val current = decode(prefs[KEY])
            prefs[KEY] = encode(current.filterNot { it.number == number })
        }
    }

    private fun decode(stored: String?): List<BipCard> {
        if (stored.isNullOrBlank()) return emptyList()
        return runCatching { json.decodeFromString<List<CardDto>>(stored) }
            .getOrNull()
            ?.map { it.toModel() }
            ?: emptyList()
    }

    private fun encode(cards: List<BipCard>): String =
        json.encodeToString(cards.map { CardDto.from(it) })

    @Serializable
    private data class CardDto(
        val number: String,
        val uid: String? = null,
        val alias: String? = null,
        val lastBalanceClp: Int? = null,
        val lastCheckedEpochMillis: Long? = null,
    ) {
        fun toModel() = BipCard(number, uid, alias, lastBalanceClp, lastCheckedEpochMillis)

        companion object {
            fun from(card: BipCard) =
                CardDto(card.number, card.uid, card.alias, card.lastBalanceClp, card.lastCheckedEpochMillis)
        }
    }

    private companion object {
        val KEY = stringPreferencesKey("bip_cards")
    }
}
