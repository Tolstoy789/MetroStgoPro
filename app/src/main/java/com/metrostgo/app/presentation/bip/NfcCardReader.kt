package com.metrostgo.app.presentation.bip

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.nfc.NfcAdapter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner

/** Estado del NFC del teléfono visto desde la pantalla. */
enum class NfcAvailability { UNSUPPORTED, DISABLED, READY }

/**
 * Activa el "modo lector" de NFC mientras esta pantalla está visible y en primer plano, y entrega
 * el UID del chip de cada tarjeta que se acerque. Solo lee el identificador público; no autentica
 * ni lee sectores protegidos de la tarjeta.
 *
 * @param onCardRead se llama en el hilo principal con los bytes del UID.
 */
@Composable
fun NfcCardReaderEffect(
    enabled: Boolean,
    onCardRead: (ByteArray) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = context.findActivity()
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context) }

    DisposableEffect(lifecycleOwner, adapter, activity, enabled) {
        if (!enabled || adapter == null || activity == null) {
            onDispose { }
        } else {
            val callback = NfcAdapter.ReaderCallback { tag ->
                val id = tag.id ?: return@ReaderCallback
                activity.runOnUiThread { onCardRead(id) }
            }
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME ->
                        runCatching { adapter.enableReaderMode(activity, callback, READER_FLAGS, null) }
                    Lifecycle.Event.ON_PAUSE ->
                        runCatching { adapter.disableReaderMode(activity) }
                    else -> {}
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                runCatching { adapter.disableReaderMode(activity) }
            }
        }
    }
}

/** Lee el estado actual del NFC (sin NFC, apagado o listo). */
fun Context.nfcAvailability(): NfcAvailability {
    val adapter = NfcAdapter.getDefaultAdapter(this) ?: return NfcAvailability.UNSUPPORTED
    return if (adapter.isEnabled) NfcAvailability.READY else NfcAvailability.DISABLED
}

private const val READER_FLAGS =
    NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_NFC_B or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
