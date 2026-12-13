package com.metrostgo.app.presentation.route

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.metrostgo.app.domain.repository.AssistantStatus

/**
 * Pregunta libre por texto o voz. El dictado usa el reconocimiento de voz del teléfono, sin
 * internet cuando el idioma está descargado; la pregunta la interpreta Gemini Nano o las reglas.
 */
@Composable
fun AskRouteCard(
    status: AssistantStatus,
    isInterpreting: Boolean,
    answer: String?,
    fewerTransfers: Boolean,
    onAsk: (String) -> Unit,
    onClearFewerTransfers: () -> Unit,
) {
    var question by rememberSaveable { mutableStateOf("") }
    var voiceError by rememberSaveable { mutableStateOf<String?>(null) }
    val focus = LocalFocusManager.current

    fun submit(text: String) {
        if (text.isBlank()) return
        focus.clearFocus()
        onAsk(text)
    }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
            question = spoken
            submit(spoken)
        }
    }

    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    if (status == AssistantStatus.AVAILABLE) "Pregunta (IA en el teléfono, sin internet)" else "Pregunta",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(start = 6.dp),
                )
            }
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("¿Cómo llego a La Moneda desde Pajaritos?") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(question) }),
                trailingIcon = {
                    Row {
                        IconButton(onClick = {
                            voiceError = null
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-CL")
                                .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                                .putExtra(RecognizerIntent.EXTRA_PROMPT, "¿A dónde vas?")
                            try {
                                voice.launch(intent)
                            } catch (e: ActivityNotFoundException) {
                                voiceError = "Este teléfono no tiene dictado por voz."
                            }
                        }) { Icon(Icons.Filled.Mic, contentDescription = "Dictar pregunta") }
                        if (isInterpreting) {
                            CircularProgressIndicator(Modifier.padding(12.dp).size(24.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = { submit(question) }, enabled = question.isNotBlank()) {
                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Preguntar")
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
            )
            (voiceError ?: answer)?.let { text ->
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
            if (fewerTransfers) {
                InputChip(
                    selected = true,
                    onClick = onClearFewerTransfers,
                    label = { Text("Menos combinaciones") },
                    trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Quitar", modifier = Modifier.size(16.dp)) },
                )
            }
        }
    }
}
