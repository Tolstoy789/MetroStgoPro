package com.metrostgo.app.presentation.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.ExpressMode
import com.metrostgo.app.domain.repository.AssistantStatus
import com.metrostgo.app.domain.repository.LocalModelState
import com.metrostgo.app.domain.model.ThemeMode
import com.metrostgo.app.domain.repository.DataUpdateResult
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.SectionCard
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(onBack: () -> Unit, viewModel: SettingsViewModel = hiltViewModel()) {
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val dataInfo by viewModel.dataInfo.collectAsStateWithLifecycle()
    val assistantStatus by viewModel.assistantStatus.collectAsStateWithLifecycle()
    val assistantBytes by viewModel.assistantDownloadedBytes.collectAsStateWithLifecycle()
    val localModel by viewModel.localModelState.collectAsStateWithLifecycle()
    val pickModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { viewModel.importLocalModel(it.toString()) }
    }
    val context = LocalContext.current

    MetroScaffold(
        title = "Ajustes",
        navigationIcon = {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Volver") }
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SectionCard("Tema") {
                ThemeMode.entries.forEach { mode ->
                    RadioRow(mode.label, prefs.themeMode == mode) { viewModel.setTheme(mode) }
                }
            }

            SectionCard("Ruta Expresa") {
                ExpressMode.entries.forEach { mode ->
                    RadioRow(mode.label, prefs.expressMode == mode) { viewModel.setExpressMode(mode) }
                }
                Text(
                    "En feriados no hay Ruta Expresa: la app conoce los feriados nacionales hasta el " +
                        "${dataInfo.holidaysCoveredUntil.format(DATE_FORMAT)}.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Preferencia por menos combinaciones") {
                val minutes = prefs.transferPenaltyMinutes.roundToInt()
                Text(if (minutes == 0) "Sin preferencia: siempre la ruta más rápida" else "Evitar combinaciones que ahorran menos de $minutes min")
                Slider(
                    value = prefs.transferPenaltyMinutes.toFloat(),
                    onValueChange = { viewModel.setTransferPenalty(it.roundToInt().toDouble()) },
                    valueRange = 0f..15f,
                    steps = 14,
                )
                Text(
                    "La caminata y la espera de cada combinación ya se cuentan en el tiempo de viaje. Esto solo cambia " +
                        "qué ruta se elige: súbela si prefieres combinar menos aunque tardes un poco más. No cambia el tiempo estimado.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Alerta de bajada") {
                val stops = prefs.alertStopsBefore
                Text(if (stops == 0) "Avisar al llegar al destino" else "Avisar $stops parada${if (stops > 1) "s" else ""} antes")
                Slider(
                    value = stops.toFloat(),
                    onValueChange = { viewModel.setAlertStopsBefore(it.roundToInt()) },
                    valueRange = 0f..3f,
                    steps = 2,
                )
                SwitchRow("Vibrar", prefs.alertVibrate, viewModel::setAlertVibrate)
                SwitchRow(
                    "Corregir con el movimiento del teléfono (beta)",
                    prefs.detectStops && viewModel.motionSensorAvailable,
                    viewModel::setDetectStops,
                    enabled = viewModel.motionSensorAvailable,
                )
                Text(
                    if (viewModel.motionSensorAvailable) {
                        "Detecta cuando el tren frena y se detiene: adelanta el aviso si el tren va más rápido de lo " +
                            "estimado y descuenta la espera en el andén. Una parada mal detectada nunca lo atrasa. " +
                            "Está en prueba: después de un viaje, comparte el registro para ajustarla."
                    } else {
                        "Este teléfono no tiene el sensor de aceleración lineal: la alerta usa solo el reloj."
                    },
                    style = MaterialTheme.typography.bodySmall,
                )
                viewModel.motionSummary?.let { summary ->
                    Text("Último viaje con detección: $summary", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { viewModel.motionShareIntent()?.let { context.startActivity(it) } }) {
                        Text("Compartir registro")
                    }
                }
            }

            SectionCard("Mapa") {
                SwitchRow("Mostrar líneas futuras (L7, L8, L9)", prefs.showFutureLines, viewModel::setShowFutureLines)
                SwitchRow("Mapa esquemático (tramos a 45° y 90°)", prefs.schematicMap, viewModel::setSchematicMap)
                Text(
                    "Apagado, las estaciones se dibujan en su posición real en la ciudad.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Asistente con IA (en el teléfono)") {
                Text("Gemini Nano (del sistema)", style = MaterialTheme.typography.titleSmall)
                Text(
                    when (assistantStatus) {
                        AssistantStatus.CHECKING -> "Revisando si este teléfono tiene Gemini Nano…"
                        AssistantStatus.AVAILABLE -> "Listo: entiende tus preguntas sin internet."
                        AssistantStatus.DOWNLOADABLE -> "Este teléfono puede usarlo. El sistema lo baja una sola vez y lo comparte entre apps."
                        AssistantStatus.DOWNLOADING ->
                            if (assistantBytes > 0) "Bajando Gemini Nano… ${assistantBytes / 1_000_000} MB" else "Bajando Gemini Nano…"
                        AssistantStatus.UNAVAILABLE -> "No disponible en este teléfono. Puedes cargar un modelo Gemma abajo."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
                when (assistantStatus) {
                    AssistantStatus.DOWNLOADABLE ->
                        OutlinedButton(onClick = viewModel::downloadAssistantModel) { Text("Descargar Gemini Nano") }
                    AssistantStatus.DOWNLOADING -> CircularProgressIndicator(Modifier.size(24.dp))
                    else -> Unit
                }

                HorizontalDivider()
                Text("Modelo Gemma propio (.litertlm)", style = MaterialTheme.typography.titleSmall)
                if (!viewModel.localModelSupported) {
                    Text("Necesita Android 12 o superior.", style = MaterialTheme.typography.bodyMedium)
                } else {
                    when (val model = localModel) {
                        LocalModelState.None -> Text("Sin modelo cargado.", style = MaterialTheme.typography.bodyMedium)
                        is LocalModelState.Importing -> {
                            val copied = model.copiedBytes / 1_000_000
                            Text(
                                if (model.totalBytes > 0) "Copiando modelo… $copied de ${model.totalBytes / 1_000_000} MB" else "Copiando modelo… $copied MB",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (model.totalBytes > 0) {
                                LinearProgressIndicator(
                                    progress = { (model.copiedBytes.toFloat() / model.totalBytes).coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                            }
                        }
                        is LocalModelState.Ready -> Text(
                            "${model.fileName} (${model.sizeBytes / 1_000_000} MB). " +
                                if (model.loaded) "Cargado en memoria." else "Se carga al hacer la primera pregunta (unos segundos).",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        is LocalModelState.Failed -> Text(model.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { pickModel.launch(arrayOf("*/*")) },
                            enabled = localModel !is LocalModelState.Importing,
                        ) { Text(if (localModel is LocalModelState.Ready) "Cambiar modelo" else "Cargar archivo .litertlm") }
                        if (localModel is LocalModelState.Ready || localModel is LocalModelState.Failed) {
                            TextButton(onClick = viewModel::deleteLocalModel) { Text("Quitar") }
                        }
                    }
                    Text(
                        "Baja un modelo Gemma en formato .litertlm (por ejemplo gemma-4-E2B-it, unos 2,6 GB, desde " +
                            "huggingface.co/litert-community) y elígelo aquí. La app lo copia a su memoria interna: después " +
                            "puedes borrar el archivo original. Si Gemini Nano está disponible, se usa primero.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    "Escribe o dicta en Ruta cosas como \"¿cómo llego a La Moneda desde Pajaritos sin tanto transbordo?\". " +
                        "La IA solo traduce la pregunta a estaciones de la red; la ruta la calcula la app.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Datos de la red") {
                val status = dataInfo.status
                Text("Versión ${dataInfo.version} (${dataInfo.source.label})")
                dataInfo.timetableFeed?.let { feed ->
                    Text(
                        "Horarios oficiales: $feed" + dataInfo.timetableValidFrom?.let { ", vigente desde el ${it.format(DATE_FORMAT)}" }.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                Text(
                    status.lastCheckedAtMillis?.let { "Última revisión: ${formatInstant(it)}" } ?: "Aún no se ha revisado si hay datos nuevos",
                    style = MaterialTheme.typography.bodySmall,
                )
                status.lastResult?.let { Text(it.label(), style = MaterialTheme.typography.bodySmall) }
                SwitchRow("Buscar datos nuevos al abrir la app", prefs.autoUpdateData, viewModel::setAutoUpdateData)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = viewModel::checkDataNow, enabled = !status.isChecking) { Text("Buscar ahora") }
                    if (status.isChecking) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
                }
                Text(
                    "Estaciones, Ruta Expresa, feriados, tarifas y horarios se actualizan sin instalar otra versión. " +
                        "Si no hay conexión o los datos publicados vienen con errores, se siguen usando los actuales.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            SectionCard("Datos") {
                OutlinedButton(onClick = viewModel::clearRecent) { Text("Borrar búsquedas recientes") }
                Text(
                    "Red y coordenadas: Wikidata (12-dic-2026). Ruta Expresa: Metro y GTFS de DTPM (L5 con el cambio del 14-dic-2026). " +
                        "Tiempos por tramo, frecuencias, combinaciones y primer/último tren: GTFS de DTPM. Tarifas y horario de la red: metro.cl. " +
                        "Servicios por estación y mejor vagón: provisorios.",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private val DATE_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM 'de' yyyy", Locale.forLanguageTag("es-CL"))
private val DATE_TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("d 'de' MMMM, HH:mm", Locale.forLanguageTag("es-CL"))

private fun formatInstant(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME_FORMAT)

private fun DataUpdateResult.label(): String = when (this) {
    is DataUpdateResult.Updated -> "Datos actualizados a la versión $version."
    DataUpdateResult.UpToDate -> "Ya tienes los datos más recientes."
    DataUpdateResult.NotDue -> "Se revisó hace poco."
    is DataUpdateResult.Failed -> "No se pudo actualizar. ${reason.take(200).trimEnd('.')}."
}

@Composable
private fun RadioRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit, enabled: Boolean = true) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}
