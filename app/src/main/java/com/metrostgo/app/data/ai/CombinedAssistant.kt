package com.metrostgo.app.data.ai

import com.metrostgo.app.domain.assistant.TripRequest
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * Elige el motor de IA: Gemini Nano si el sistema lo ofrece (no ocupa memoria de la app) y, si
 * no, el modelo Gemma que el usuario haya cargado. Si el primero falla se prueba el segundo.
 */
@Singleton
class CombinedAssistant @Inject constructor(
    private val nano: GeminiNanoAssistant,
    private val gemma: LiteRtGemmaAssistant,
) : OnDeviceAssistant {

    private val _status = MutableStateFlow(compute())
    override val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    override val downloadedBytes: StateFlow<Long> = nano.downloadedBytes

    override val engineName: String?
        get() = when {
            nano.status.value == AssistantStatus.AVAILABLE -> nano.engineName
            gemma.status.value == AssistantStatus.AVAILABLE -> gemma.engineName
            else -> null
        }

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            combine(nano.status, gemma.status) { _, _ -> compute() }.collect { _status.value = it }
        }
    }

    private fun compute(): AssistantStatus = AssistantStatus.merge(nano.status.value, gemma.status.value)

    override suspend fun refreshStatus() {
        nano.refreshStatus()
        gemma.refreshStatus()
        _status.value = compute()
    }

    override suspend fun download() = nano.download()

    override suspend fun interpret(question: String, stationNames: List<String>): TripRequest? {
        if (nano.status.value == AssistantStatus.AVAILABLE) {
            nano.interpret(question, stationNames)?.let { return it }
        }
        return if (gemma.status.value == AssistantStatus.AVAILABLE) gemma.interpret(question, stationNames) else null
    }
}
