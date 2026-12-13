package com.metrostgo.app.data.ai

import android.util.Log
import com.google.mlkit.genai.common.DownloadStatus
import com.google.mlkit.genai.common.FeatureStatus
import com.google.mlkit.genai.prompt.Generation
import com.google.mlkit.genai.prompt.GenerativeModel
import com.google.mlkit.genai.prompt.TextPart
import com.google.mlkit.genai.prompt.generateContentRequest
import com.metrostgo.app.domain.assistant.TripRequest
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Gemini Nano a través de ML Kit GenAI (Prompt API): el modelo lo administra el sistema (AICore),
 * corre en el chip de IA del teléfono, no pesa en el APK y funciona sin internet. En teléfonos sin
 * soporte el estado queda en [AssistantStatus.UNAVAILABLE] y la app usa sus reglas.
 */
@Singleton
class GeminiNanoAssistant @Inject constructor() : OnDeviceAssistant {

    private val model: GenerativeModel? by lazy {
        runCatching { Generation.getClient() }.onFailure { Log.w(TAG, "Prompt API no disponible", it) }.getOrNull()
    }

    override val engineName: String = "Gemini Nano"

    private val _status = MutableStateFlow(AssistantStatus.CHECKING)
    override val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    private val _downloadedBytes = MutableStateFlow(0L)
    override val downloadedBytes: StateFlow<Long> = _downloadedBytes.asStateFlow()

    /** Una inferencia a la vez: el modelo del sistema es compartido. */
    private val inference = Mutex()
    private var warmedUp = false

    override suspend fun refreshStatus() {
        val client = model ?: run {
            _status.value = AssistantStatus.UNAVAILABLE
            return
        }
        _status.value = try {
            val featureStatus = client.checkStatus()
            when (featureStatus) {
                FeatureStatus.AVAILABLE -> AssistantStatus.AVAILABLE
                FeatureStatus.DOWNLOADABLE -> AssistantStatus.DOWNLOADABLE
                FeatureStatus.DOWNLOADING -> AssistantStatus.DOWNLOADING
                else -> AssistantStatus.UNAVAILABLE
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "No se pudo consultar Gemini Nano", e)
            AssistantStatus.UNAVAILABLE
        }
    }

    override suspend fun download() {
        val client = model ?: return
        _status.value = AssistantStatus.DOWNLOADING
        _downloadedBytes.value = 0L
        try {
            client.download().collect { progress ->
                when (progress) {
                    is DownloadStatus.DownloadProgress -> _downloadedBytes.value = progress.totalBytesDownloaded
                    is DownloadStatus.DownloadFailed -> Log.w(TAG, "Falló la descarga de Gemini Nano", progress.e)
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Falló la descarga de Gemini Nano", e)
        }
        refreshStatus()
    }

    override suspend fun interpret(question: String, stationNames: List<String>): TripRequest? {
        val client = model ?: return null
        if (_status.value != AssistantStatus.AVAILABLE) return null
        return withContext(Dispatchers.Default) {
            inference.withLock {
                try {
                    if (!warmedUp) {
                        client.warmup()
                        warmedUp = true
                    }
                    val request = generateContentRequest(TextPart(TripPrompt.build(question, stationNames))) {
                        temperature = 0f
                        topK = 1
                        maxOutputTokens = MAX_OUTPUT_TOKENS
                    }
                    val response = withTimeoutOrNull(TIMEOUT_MILLIS) { client.generateContent(request) }
                    val text = response?.candidates?.firstOrNull()?.text
                    TripPrompt.parse(text).also { if (it == null) Log.w(TAG, "Respuesta no legible: $text") }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Gemini Nano no pudo responder", e)
                    null
                }
            }
        }
    }

    private companion object {
        const val TAG = "GeminiNano"
        const val MAX_OUTPUT_TOKENS = 120
        const val TIMEOUT_MILLIS = 15_000L
    }
}
