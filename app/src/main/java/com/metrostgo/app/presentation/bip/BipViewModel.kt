package com.metrostgo.app.presentation.bip

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.metrostgo.app.domain.bip.BipCardNumber
import com.metrostgo.app.domain.model.BipBalance
import com.metrostgo.app.domain.model.BipBalanceResult
import com.metrostgo.app.domain.model.BipCard
import com.metrostgo.app.domain.repository.BipCardsRepository
import com.metrostgo.app.domain.usecase.ConsultBipBalanceUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Estado de la consulta de saldo bip! */
data class BipUiState(
    val savedCards: List<BipCard> = emptyList(),
    /** Lo que el usuario escribió en el campo del número. */
    val numberInput: String = "",
    /** UID (hex) de la última tarjeta acercada por NFC, si la hubo. */
    val lastUid: String? = null,
    /** Posibles números derivados del UID, para ofrecerlos como sugerencia. */
    val uidCandidates: List<String> = emptyList(),
    val loading: Boolean = false,
    /** Resultado de la última consulta con éxito. */
    val balance: BipBalance? = null,
    val checkedAtMillis: Long? = null,
    /** true si la tarjeta consultada ya está guardada. */
    val resultIsSaved: Boolean = false,
    /** Mensaje de error o aviso para el usuario. */
    val message: String? = null,
    /** true cuando acaba de leerse una tarjeta por NFC (para dar aviso en pantalla). */
    val cardJustRead: Boolean = false,
) {
    val canConsult: Boolean get() = !loading && BipCardNumber.normalize(numberInput) != null
}

@HiltViewModel
class BipViewModel @Inject constructor(
    private val consultBalance: ConsultBipBalanceUseCase,
    private val cardsRepository: BipCardsRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(BipUiState())
    val uiState: StateFlow<BipUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            cardsRepository.cards.collect { cards ->
                _uiState.update { it.copy(savedCards = cards) }
            }
        }
    }

    fun setNumber(raw: String) {
        // Solo dígitos, con un tope para no dejar pegar textos enormes.
        val digits = raw.filter { it.isDigit() }.take(16)
        _uiState.update { it.copy(numberInput = digits) }
    }

    /** La pantalla acercó una tarjeta por NFC y entrega su UID (bytes del chip). */
    fun onCardRead(uid: ByteArray) {
        val hex = BipCardNumber.uidToHex(uid)
        val known = _uiState.value.savedCards.firstOrNull { it.uid == hex }
        if (known != null) {
            // Ya la conocemos: consulta directa con su número.
            _uiState.update {
                it.copy(lastUid = hex, uidCandidates = emptyList(), numberInput = known.number, cardJustRead = true)
            }
            consult(known.number)
            return
        }
        val candidates = BipCardNumber.candidatesFromUid(uid)
        _uiState.update {
            it.copy(
                lastUid = hex,
                uidCandidates = candidates,
                numberInput = candidates.firstOrNull() ?: it.numberInput,
                cardJustRead = true,
                message = "Tarjeta detectada. Confirma el número impreso y consulta el saldo; después puedes guardarla para la próxima.",
            )
        }
    }

    fun consultCurrent() = consult(_uiState.value.numberInput)

    fun consultSaved(card: BipCard) {
        _uiState.update { it.copy(numberInput = card.number, lastUid = card.uid, uidCandidates = emptyList()) }
        consult(card.number)
    }

    fun useCandidate(candidate: String) {
        _uiState.update { it.copy(numberInput = candidate) }
    }

    private fun consult(number: String) {
        if (_uiState.value.loading) return
        _uiState.update { it.copy(loading = true, message = null, cardJustRead = false) }
        viewModelScope.launch {
            when (val result = consultBalance(number)) {
                is BipBalanceResult.Success -> {
                    val now = System.currentTimeMillis()
                    val resolvedNumber = result.balance.number
                    val saved = _uiState.value.savedCards.firstOrNull { it.number == resolvedNumber }
                    _uiState.update {
                        it.copy(
                            loading = false,
                            balance = result.balance,
                            checkedAtMillis = now,
                            resultIsSaved = saved != null,
                            message = null,
                        )
                    }
                    // Si ya estaba guardada, refresca su saldo y hora (y el UID si faltaba).
                    if (saved != null) {
                        cardsRepository.save(
                            saved.copy(
                                uid = saved.uid ?: _uiState.value.lastUid,
                                lastBalanceClp = result.balance.balanceClp,
                                lastCheckedEpochMillis = now,
                            )
                        )
                    }
                }
                is BipBalanceResult.Failure ->
                    _uiState.update { it.copy(loading = false, message = result.message) }
            }
        }
    }

    /** Guarda la tarjeta consultada para tenerla a mano (y reconocerla por NFC). */
    fun saveCurrent(alias: String?) {
        val balance = _uiState.value.balance ?: return
        viewModelScope.launch {
            cardsRepository.save(
                BipCard(
                    number = balance.number,
                    uid = _uiState.value.lastUid,
                    alias = alias?.trim()?.takeIf { it.isNotEmpty() },
                    lastBalanceClp = balance.balanceClp,
                    lastCheckedEpochMillis = _uiState.value.checkedAtMillis,
                )
            )
            _uiState.update { it.copy(resultIsSaved = true) }
        }
    }

    fun removeCard(number: String) {
        viewModelScope.launch { cardsRepository.remove(number) }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(message = null) }
    }
}
