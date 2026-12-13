package com.metrostgo.app.data.ai

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.metrostgo.app.domain.assistant.TripRequest
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.LocalModelState
import com.metrostgo.app.domain.repository.LocalModelStore
import com.metrostgo.app.domain.repository.OnDeviceAssistant
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Modelo Gemma propio (archivo .litertlm) con LiteRT-LM. El usuario lo baja (por ejemplo de
 * huggingface.co/litert-community) y lo elige en Ajustes; la app lo copia a su almacenamiento
 * interno, lo carga en la GPU (o en la CPU si la GPU falla) la primera vez que se pregunta algo y
 * lo libera tras unos minutos sin uso.
 */
@Singleton
class LiteRtGemmaAssistant @Inject constructor(
    @ApplicationContext private val context: Context,
) : OnDeviceAssistant, LocalModelStore {

    private val dir = File(context.filesDir, "models")
    private val modelFile = File(dir, MODEL_FILE)
    private val nameFile = File(dir, NAME_FILE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Protege el motor y el archivo: una inferencia, carga o copia a la vez. */
    private val lock = Mutex()
    private var engine: Engine? = null
    private var idleClose: Job? = null
    private var importJob: Job? = null

    override val isSupported: Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    private val _state = MutableStateFlow(storedState())
    override val state: StateFlow<LocalModelState> = _state.asStateFlow()

    private val _status = MutableStateFlow(statusOf(_state.value))
    override val status: StateFlow<AssistantStatus> = _status.asStateFlow()

    override val downloadedBytes: StateFlow<Long> = MutableStateFlow(0L)

    override val engineName: String
        get() = (_state.value as? LocalModelState.Ready)?.fileName?.let(ModelNames::displayName) ?: "Gemma"

    private fun setState(state: LocalModelState) {
        _state.value = state
        _status.value = statusOf(state)
    }

    private fun statusOf(state: LocalModelState): AssistantStatus =
        if (isSupported && state is LocalModelState.Ready) AssistantStatus.AVAILABLE else AssistantStatus.UNAVAILABLE

    private fun storedState(): LocalModelState =
        if (modelFile.isFile && modelFile.length() > 0) {
            LocalModelState.Ready(nameFile.takeIf { it.isFile }?.readText()?.trim().orEmpty().ifEmpty { MODEL_FILE }, modelFile.length())
        } else {
            LocalModelState.None
        }

    override suspend fun refreshStatus() {
        if (_state.value !is LocalModelState.Importing && _state.value !is LocalModelState.Failed) setState(storedState().withLoaded())
    }

    override suspend fun download() = Unit

    override fun import(uri: String) {
        if (importJob?.isActive == true) return
        importJob = scope.launch {
            lock.withLock {
                closeEngine()
                val source = Uri.parse(uri)
                val (name, size) = describe(source)
                if (!name.endsWith(".litertlm", ignoreCase = true)) {
                    setState(LocalModelState.Failed("El archivo debe ser un modelo .litertlm (elegiste \"$name\").", name))
                    return@withLock
                }
                dir.mkdirs()
                val freeAfterCopy = dir.usableSpace - (if (size > 0) size else 0L) + (if (modelFile.isFile) modelFile.length() else 0L)
                if (size > 0 && freeAfterCopy < MIN_FREE_BYTES) {
                    setState(LocalModelState.Failed("No hay espacio: el modelo pesa ${size / MB} MB.", name))
                    return@withLock
                }
                val temp = File(dir, "$MODEL_FILE.tmp")
                try {
                    setState(LocalModelState.Importing(0L, size))
                    val input = context.contentResolver.openInputStream(source) ?: error("No se pudo abrir el archivo")
                    input.use { stream ->
                        temp.outputStream().use { out ->
                            val buffer = ByteArray(1 shl 20)
                            var copied = 0L
                            var reported = 0L
                            while (true) {
                                val read = stream.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read)
                                copied += read
                                if (copied - reported >= PROGRESS_STEP_BYTES) {
                                    reported = copied
                                    setState(LocalModelState.Importing(copied, size))
                                }
                            }
                        }
                    }
                    modelFile.delete()
                    if (!temp.renameTo(modelFile)) error("No se pudo guardar el modelo")
                    nameFile.writeText(name)
                    setState(LocalModelState.Ready(name, modelFile.length()))
                } catch (e: CancellationException) {
                    temp.delete()
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Falló la copia del modelo", e)
                    temp.delete()
                    setState(LocalModelState.Failed("No se pudo copiar el modelo: ${e.message ?: e.javaClass.simpleName}", name))
                }
            }
        }
    }

    override suspend fun delete() {
        importJob?.cancel()
        withContext(Dispatchers.IO) {
            lock.withLock {
                closeEngine()
                modelFile.delete()
                nameFile.delete()
                File(dir, "$MODEL_FILE.tmp").delete()
                setState(LocalModelState.None)
            }
        }
    }

    override suspend fun interpret(question: String, stationNames: List<String>): TripRequest? {
        if (_status.value != AssistantStatus.AVAILABLE) return null
        return withContext(Dispatchers.IO) {
            lock.withLock {
                val loaded = ensureEngine() ?: return@withLock null
                idleClose?.cancel()
                try {
                    val config = ConversationConfig(samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0))
                    val text = loaded.createConversation(config).use { conversation ->
                        conversation.sendMessage(TripPrompt.build(question, stationNames), maxOutputToken = MAX_OUTPUT_TOKENS).toString()
                    }
                    TripPrompt.parse(text).also { if (it == null) Log.w(TAG, "Respuesta no legible: $text") }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Gemma no pudo responder", e)
                    null
                } finally {
                    scheduleIdleClose()
                }
            }
        }
    }

    /** Carga el modelo (GPU y, si falla, CPU). Debe llamarse con [lock] tomado. */
    private fun ensureEngine(): Engine? {
        engine?.let { return it }
        val name = (_state.value as? LocalModelState.Ready)?.fileName
        var lastError: Throwable? = null
        for (backend in listOf(Backend.GPU(), Backend.CPU())) {
            val candidate = Engine(
                EngineConfig(
                    modelPath = modelFile.absolutePath,
                    backend = backend,
                    maxNumTokens = MAX_TOKENS,
                    cacheDir = context.cacheDir.absolutePath,
                ),
            )
            try {
                candidate.initialize()
                engine = candidate
                setState(storedState().withLoaded())
                Log.i(TAG, "Modelo cargado con $backend")
                return candidate
            } catch (e: Throwable) {
                lastError = e
                Log.w(TAG, "No se pudo cargar el modelo con $backend", e)
                runCatching { candidate.close() }
            }
        }
        setState(LocalModelState.Failed("No se pudo cargar el modelo: ${lastError?.message ?: "error desconocido"}", name))
        return null
    }

    private fun scheduleIdleClose() {
        idleClose?.cancel()
        idleClose = scope.launch {
            delay(IDLE_CLOSE_MILLIS)
            lock.withLock {
                closeEngine()
                if (_state.value is LocalModelState.Ready) setState(storedState())
            }
        }
    }

    private fun closeEngine() {
        engine?.let { runCatching { it.close() } }
        engine = null
    }

    private fun LocalModelState.withLoaded(): LocalModelState =
        if (this is LocalModelState.Ready) copy(loaded = engine != null) else this

    private fun describe(uri: Uri): Pair<String, Long> {
        var name = uri.lastPathSegment ?: MODEL_FILE
        var size = -1L
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    cursor.getString(0)?.let { name = it }
                    if (!cursor.isNull(1)) size = cursor.getLong(1)
                }
            }
        }
        return name to size
    }

    companion object {
        private const val TAG = "GemmaLiteRt"
        private const val MODEL_FILE = "assistant.litertlm"
        private const val NAME_FILE = "assistant.name"
        private const val MB = 1_000_000L
        private const val MIN_FREE_BYTES = 300 * MB
        private const val PROGRESS_STEP_BYTES = 16 * MB
        private const val MAX_TOKENS = 2048
        private const val MAX_OUTPUT_TOKENS = 160
        private const val IDLE_CLOSE_MILLIS = 3 * 60_000L
    }
}
