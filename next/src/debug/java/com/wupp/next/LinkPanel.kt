package com.wupp.next

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.zxing.BarcodeFormat
import com.google.zxing.WriterException
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun LinkPanel(linked: LinkedAccounts) {
    val slots by linked.links.collectAsStateWithLifecycle()
    val limited by linked.host.limited.collectAsStateWithLifecycle()
    if (limited) Text(stringResource(R.string.link_limited), style = MaterialTheme.typography.bodySmall)
    var selected by remember { mutableStateOf<Int?>(null) }
    var connecting by remember { mutableStateOf(false) }
    val empty = slots.indexOfFirst { it.phase in listOf(LinkPhase.Empty, LinkPhase.Unlinked, LinkPhase.LocalOnly) }
    if (empty >= 0) {
        FilledTonalButton({ selected = empty }, Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.link_title))
        }
    }
    slots.forEachIndexed { index, status ->
        if (status.phase == LinkPhase.Empty) return@forEachIndexed
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.link_account, index + 1), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(when (status.phase) {
                    LinkPhase.Online -> R.string.link_online
                    LinkPhase.Offline -> R.string.home_offline
                    LinkPhase.Cooling -> R.string.link_wait
                    LinkPhase.Outdated -> R.string.link_outdated
                    LinkPhase.Unlinked -> R.string.link_removed
                    LinkPhase.LocalOnly -> R.string.link_local_only
                    LinkPhase.Blocked -> R.string.link_signed_out
                    LinkPhase.Failed -> R.string.link_error
                    LinkPhase.Unavailable -> R.string.link_unavailable
                    else -> R.string.account_loading
                }), style = MaterialTheme.typography.bodySmall)
            }
            when (status.phase) {
                LinkPhase.Online, LinkPhase.Offline -> TextButton({ selected = index }) {
                    Text(stringResource(R.string.link_unlink))
                }
                LinkPhase.Failed -> TextButton({ selected = index }) {
                    Text(stringResource(R.string.link_retry))
                }
                LinkPhase.Blocked -> TextButton({ linked.remove(index) }) {
                    Text(stringResource(R.string.link_remove))
                }
                else -> Unit
            }
        }
    }
    val index = selected ?: return
    val current = slots[index]
    val unlink = current.phase == LinkPhase.Online || current.phase == LinkPhase.Offline
    fun dismiss() {
        if (connecting) linked.cancel(index)
        selected = null
        connecting = false
    }
    // A pairing request belongs to the visible dialog. Never cancel an authenticated session.
    DisposableEffect(index) {
        onDispose { if (connecting) linked.cancel(index) }
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { dismiss() }
    LaunchedEffect(current.phase) {
        if (connecting && current.phase !in listOf(LinkPhase.Opening, LinkPhase.Pairing)) dismiss()
    }
    AlertDialog(
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
        onDismissRequest = ::dismiss,
        title = { Text(stringResource(R.string.link_account, index + 1)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                when {
                    connecting -> {
                        Text(stringResource(R.string.link_scan))
                        key(current.qr) {
                            val qr = current.qr
                            if (qr == null) CircularProgressIndicator() else PairingCode(qr)
                        }
                    }
                    unlink -> Text(stringResource(R.string.link_confirm))
                    else -> {
                        Text(stringResource(R.string.link_warning))
                        Text(stringResource(R.string.link_background))
                        Text(stringResource(R.string.link_scope))
                    }
                }
            }
        },
        confirmButton = {
            if (!connecting) Button(onClick = {
                if (unlink) {
                    linked.unlink(index)
                    dismiss()
                } else {
                    connecting = true
                    linked.connect(index)
                }
            }) { Text(stringResource(if (unlink) R.string.link_unlink else R.string.link_title)) }
        },
        dismissButton = { TextButton(::dismiss) { Text(stringResource(R.string.account_cancel)) } },
    )
}

@Composable
private fun PairingCode(qr: WebState.Pairing) {
    val image by produceState<Bitmap?>(null, qr) {
        val bitmap = withContext(Dispatchers.Default) { renderCode(qr.code) }
        val remaining = qr.expiresAt - SystemClock.now()
        if (bitmap != null && remaining > 0) {
            value = bitmap
            delay(remaining)
            value = null
        }
    }
    val bitmap = image
    if (bitmap == null) CircularProgressIndicator()
    else Image(bitmap.asImageBitmap(), stringResource(R.string.link_scan),
        Modifier.fillMaxWidth().aspectRatio(1f))
}

internal fun renderCode(code: String): Bitmap? {
    if (code.isBlank() || code.length > 2953) return null
    val matrix = try {
        QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 640, 640)
    } catch (_: WriterException) {
        return null
    }
    val pixels = IntArray(matrix.width * matrix.height) { i ->
        if (matrix[i % matrix.width, i / matrix.width]) android.graphics.Color.BLACK else android.graphics.Color.WHITE
    }
    return Bitmap.createBitmap(pixels, matrix.width, matrix.height, Bitmap.Config.ARGB_8888)
}
