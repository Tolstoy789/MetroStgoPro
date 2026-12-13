package com.metrostgo.app.domain.usecase

import com.metrostgo.app.domain.assistant.InterpretationSource
import com.metrostgo.app.domain.assistant.RuleBasedTripParser
import com.metrostgo.app.domain.assistant.StationMatcher
import com.metrostgo.app.domain.assistant.TripInterpretation
import com.metrostgo.app.domain.model.Station
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.MetroNetworkRepository
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import javax.inject.Inject

/**
 * Traduce una pregunta libre ("¿cómo llego a La Moneda desde Pajaritos sin tanto transbordo?")
 * a origen, destino y preferencias.
 *
 * Si el teléfono tiene el modelo de IA local se usa primero; sus nombres de estación se validan
 * contra la red real, así que nunca inventa una estación. Lo que el modelo no entrega lo completan
 * las reglas de la app, que también funcionan solas en teléfonos sin el modelo.
 */
class InterpretTripQuestionUseCase @Inject constructor(
    private val networkRepository: MetroNetworkRepository,
    private val assistant: OnDeviceAssistant,
) {
    @Volatile
    private var cachedMatcher: Pair<List<Station>, StationMatcher>? = null

    suspend operator fun invoke(question: String): TripInterpretation {
        if (question.isBlank()) return TripInterpretation()
        val stations = networkRepository.getStations().filter { it.isOperational }
        val matcher = matcherFor(stations)
        val rules = RuleBasedTripParser(matcher).parse(question)

        if (assistant.status.value == AssistantStatus.CHECKING) assistant.refreshStatus()
        if (assistant.status.value != AssistantStatus.AVAILABLE) return rules
        val names = stations.map { it.name }.distinct().sorted()
        val engineName = assistant.engineName
        val ai = assistant.interpret(question, names) ?: return rules

        val aiOrigin = ai.originText?.let(matcher::best)
        val aiDestination = ai.destinationText?.let(matcher::best)?.takeIf { it != aiOrigin }
        val origin = aiOrigin ?: rules.origin?.takeIf { it != aiDestination }
        val destination = aiDestination ?: rules.destination?.takeIf { it != origin }
        return TripInterpretation(
            origin = origin,
            destination = destination,
            fromCurrentLocation = origin == null && (ai.fromCurrentLocation || rules.fromCurrentLocation),
            fewerTransfers = ai.fewerTransfers || rules.fewerTransfers,
            expressMode = ai.expressMode ?: rules.expressMode,
            departureTime = ai.departureTime ?: rules.departureTime,
            source = InterpretationSource.ON_DEVICE_AI,
            engineName = engineName,
        )
    }

    private fun matcherFor(stations: List<Station>): StationMatcher {
        cachedMatcher?.let { (cachedStations, matcher) -> if (cachedStations == stations) return matcher }
        return StationMatcher(stations).also { cachedMatcher = stations to it }
    }
}
