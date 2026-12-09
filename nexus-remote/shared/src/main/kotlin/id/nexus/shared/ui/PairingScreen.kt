package id.nexus.shared.ui

import android.content.Context
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import id.nexus.shared.DeviceRole
import id.nexus.shared.pairing.PairingViewModel
import id.nexus.shared.pairing.Step
import id.nexus.shared.rtc.IceConfig
import id.nexus.shared.rtc.LinkState

private fun scanQr(context: Context, onText: (String) -> Unit, onError: (String) -> Unit) {
    val options = GmsBarcodeScannerOptions.Builder()
        .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
        .build()
    GmsBarcodeScanning.getClient(context, options).startScan()
        .addOnSuccessListener { barcode -> barcode.rawValue?.let(onText) }
        .addOnFailureListener { e -> onError(e.message ?: "Pemindaian gagal") }
}

private fun statusText(state: LinkState) = when (state) {
    LinkState.IDLE -> "Belum terhubung"
    LinkState.GATHERING -> "Menyiapkan kandidat jaringan…"
    LinkState.WAITING -> "Menunggu pasangan"
    LinkState.CONNECTING -> "Menyambungkan…"
    LinkState.CONNECTED -> "Terhubung"
    LinkState.FAILED -> "Koneksi gagal atau terputus"
    LinkState.CLOSED -> "Ditutup"
}

@Composable
fun PairingScreen(role: DeviceRole, vm: PairingViewModel = viewModel()) {
    val ui by vm.ui.collectAsState()
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val roleName = if (role == DeviceRole.CONTROLLER) "Controller" else "Client"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("NEXUS $roleName", style = MaterialTheme.typography.headlineSmall)
        Text(statusText(ui.link), style = MaterialTheme.typography.titleMedium)
        ui.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

        when (ui.step) {
            Step.IDLE -> if (role == DeviceRole.CONTROLLER) {
                Text("Pindai QR undangan yang tampil di Client.")
                Button(
                    enabled = !ui.busy,
                    onClick = { scanQr(context, vm::acceptOffer, vm::showError) },
                ) { Text(if (ui.busy) "Memproses…" else "Pindai QR Client") }
                PasteRow("Atau tempel kode undangan", "Sambungkan", vm::acceptOffer)
            } else {
                Text("Buat QR undangan, lalu pindai dari Controller.")
                Button(enabled = !ui.busy, onClick = vm::startOffer) {
                    Text(if (ui.busy) "Menyiapkan…" else "Buat QR undangan")
                }
            }

            Step.SHOW_OFFER -> {
                Text("1. Pindai QR ini dari Controller.")
                QrBlock(ui.qr, ui.payload) { clipboard.setText(AnnotatedString(it)) }
                Text("2. Setelah Controller menampilkan QR jawaban, pindai di sini.")
                Button(
                    enabled = !ui.busy,
                    onClick = { scanQr(context, vm::acceptAnswer, vm::showError) },
                ) { Text("Pindai QR jawaban") }
                PasteRow("Atau tempel kode jawaban", "Terapkan", vm::acceptAnswer)
            }

            Step.SHOW_ANSWER -> {
                Text("Tunjukkan QR jawaban ini ke Client, lalu pindai dari Client.")
                QrBlock(ui.qr, ui.payload) { clipboard.setText(AnnotatedString(it)) }
            }

            Step.CONNECTED -> {
                Text("Data channel aktif. Koneksi P2P berhasil.")
                Button(onClick = vm::ping) { Text("Kirim ping") }
                ui.rttMs?.let { Text("RTT terakhir: $it ms") }
                ui.log.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }

        if (ui.step == Step.IDLE) {
            Text(
                if (IceConfig.hasTurn) "Relay TURN aktif."
                else "Tanpa TURN: beda jaringan bisa gagal pada NAT yang ketat.",
                style = MaterialTheme.typography.bodySmall,
            )
        } else {
            OutlinedButton(onClick = vm::reset) { Text("Ulangi dari awal") }
        }
    }
}

@Composable
private fun QrBlock(qr: android.graphics.Bitmap?, payload: String?, onCopy: (String) -> Unit) {
    qr?.let {
        Image(
            bitmap = it.asImageBitmap(),
            contentDescription = "QR pairing",
            modifier = Modifier.fillMaxWidth().aspectRatio(1f),
        )
    }
    payload?.let {
        OutlinedButton(onClick = { onCopy(it) }) { Text("Salin kode (${it.length} karakter)") }
    }
}

@Composable
private fun PasteRow(label: String, action: String, onSubmit: (String) -> Unit) {
    var text by remember { mutableStateOf("") }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it },
        label = { Text(label) },
        maxLines = 3,
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedButton(enabled = text.isNotBlank(), onClick = { onSubmit(text) }) { Text(action) }
}
