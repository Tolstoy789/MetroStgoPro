package com.metrostgo.app.presentation.bip

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contactless
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.metrostgo.app.domain.model.BipCard
import com.metrostgo.app.presentation.components.MetroScaffold
import com.metrostgo.app.presentation.components.SectionCard
import com.metrostgo.app.presentation.components.formatClp
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BipScreen(viewModel: BipViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Estado del NFC: se vuelve a leer cada vez que la pantalla vuelve al frente (p. ej. tras
    // activar el NFC en Ajustes).
    var availability by remember { mutableStateOf(context.nfcAvailability()) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) availability = context.nfcAvailability()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    NfcCardReaderEffect(enabled = availability == NfcAvailability.READY) { uid ->
        viewModel.onCardRead(uid)
    }

    MetroScaffold(title = "Saldo bip!") { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            NfcStatusCard(
                availability = availability,
                cardJustRead = state.cardJustRead,
                onOpenNfcSettings = {
                    runCatching { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                },
            )

            state.balance?.let { balance ->
                BalanceCard(
                    numberDisplay = state.savedCards.firstOrNull { it.number == balance.number }?.displayName
                        ?: balance.number,
                    balanceClp = balance.balanceClp,
                    checkedAtMillis = state.checkedAtMillis,
                    isSaved = state.resultIsSaved,
                    onSave = { alias -> viewModel.saveCurrent(alias) },
                )
            }

            state.message?.let { message ->
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    ),
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = viewModel::dismissMessage) { Text("Ok") }
                    }
                }
            }

            SectionCard("Consultar por número") {
                Text(
                    "Escribe el número impreso en tu tarjeta, o acércala al teléfono para que lo complete.",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = state.numberInput,
                    onValueChange = viewModel::setNumber,
                    label = { Text("Número de la tarjeta") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (state.uidCandidates.isNotEmpty()) {
                    Text("Sugerencias del chip:", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        state.uidCandidates.forEach { candidate ->
                            AssistChip(
                                onClick = { viewModel.useCandidate(candidate) },
                                label = { Text(candidate) },
                            )
                        }
                    }
                }
                Button(
                    onClick = viewModel::consultCurrent,
                    enabled = state.canConsult,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (state.loading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                    } else {
                        Text("Consultar saldo")
                    }
                }
            }

            if (state.savedCards.isNotEmpty()) {
                SectionCard("Mis tarjetas") {
                    state.savedCards.forEach { card ->
                        SavedCardRow(
                            card = card,
                            onConsult = { viewModel.consultSaved(card) },
                            onRemove = { viewModel.removeCard(card.number) },
                        )
                    }
                }
            }

            Text(
                "El saldo viene del portal oficial de Metro (vía RedBip) y puede atrasarse uno a tres " +
                    "días respecto de tu último uso.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun NfcStatusCard(
    availability: NfcAvailability,
    cardJustRead: Boolean,
    onOpenNfcSettings: () -> Unit,
) {
    val (title, detail) = when {
        cardJustRead -> "Tarjeta detectada" to "Confirma el número y consulta el saldo."
        availability == NfcAvailability.READY -> "Acerca tu tarjeta bip!" to
            "Apóyala contra la parte de atrás del teléfono para leer su número."
        availability == NfcAvailability.DISABLED -> "El NFC está apagado" to
            "Actívalo para leer la tarjeta, o escribe el número más abajo."
        else -> "Tu teléfono no tiene NFC" to "No importa: escribe el número de la tarjeta más abajo."
    }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Contactless,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(36.dp),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                Text(
                    detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
                if (availability == NfcAvailability.DISABLED) {
                    TextButton(onClick = onOpenNfcSettings) { Text("Activar NFC") }
                }
            }
        }
    }
}

@Composable
private fun BalanceCard(
    numberDisplay: String,
    balanceClp: Int,
    checkedAtMillis: Long?,
    isSaved: Boolean,
    onSave: (String?) -> Unit,
) {
    var showSaveField by remember { mutableStateOf(false) }
    var alias by remember { mutableStateOf("") }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.CreditCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Tarjeta $numberDisplay", style = MaterialTheme.typography.titleSmall)
            }
            Text(
                formatClp(balanceClp),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "Saldo oficial" + (checkedAtMillis?.let { " · consultado ${relativeTime(it)}" } ?: ""),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!isSaved) {
                if (showSaveField) {
                    OutlinedTextField(
                        value = alias,
                        onValueChange = { alias = it.take(24) },
                        label = { Text("Nombre (opcional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onSave(alias) }) { Text("Guardar") }
                        TextButton(onClick = { showSaveField = false }) { Text("Cancelar") }
                    }
                } else {
                    OutlinedButton(
                        onClick = { showSaveField = true },
                        modifier = Modifier.padding(top = 8.dp),
                    ) { Text("Guardar para la próxima") }
                }
            }
        }
    }
}

@Composable
private fun SavedCardRow(card: BipCard, onConsult: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(card.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            val subtitle = card.lastBalanceClp?.let { saldo ->
                "Último: ${formatClp(saldo)}" + (card.lastCheckedEpochMillis?.let { " · ${relativeTime(it)}" } ?: "")
            } ?: "Sin consultas aún"
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = onConsult) { Text("Consultar") }
        IconButton(onClick = onRemove) {
            Icon(Icons.Filled.Delete, contentDescription = "Eliminar tarjeta")
        }
    }
}

/** Nombre a mostrar: el alias si lo tiene, si no el número. */
private val BipCard.displayName: String
    get() = alias?.takeIf { it.isNotBlank() }?.let { "$it ($number)" } ?: number

/** Texto relativo sencillo ("recién", "hace 5 min", "hace 2 h", "hace 3 días"). */
private fun relativeTime(epochMillis: Long): String {
    val diff = (System.currentTimeMillis() - epochMillis).coerceAtLeast(0)
    val minutes = TimeUnit.MILLISECONDS.toMinutes(diff)
    val hours = TimeUnit.MILLISECONDS.toHours(diff)
    val days = TimeUnit.MILLISECONDS.toDays(diff)
    return when {
        minutes < 1 -> "recién"
        minutes < 60 -> "hace $minutes min"
        hours < 24 -> "hace $hours h"
        days == 1L -> "hace 1 día"
        else -> "hace $days días"
    }
}
