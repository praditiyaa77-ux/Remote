package id.nexus.shared.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.projection.MediaProjectionManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning
import id.nexus.shared.DeviceRole
import id.nexus.shared.accessibility.NexusAccessibilityService
import id.nexus.shared.control.GlobalKey
import id.nexus.shared.pairing.PairingViewModel
import id.nexus.shared.pairing.PairingViewModelFactory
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

@Composable
fun PairingScreen(role: DeviceRole) {
    val context = LocalContext.current
    val vm: PairingViewModel = viewModel(
        factory = PairingViewModelFactory(context.applicationContext as Application, role),
    )
    val ui by vm.ui.collectAsState()
    val clipboard = LocalClipboardManager.current
    val isController = role == DeviceRole.CONTROLLER

    LaunchedEffect(ui.link) {
        if (!isController && ui.link == LinkState.CONNECTED) vm.announceScreenSize()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Header(isController, ui.link)
        Stepper(
            when (ui.step) {
                Step.IDLE -> 0
                Step.SHOW_OFFER, Step.SHOW_ANSWER -> 1
                Step.CONNECTED -> 2
            }
        )
        ui.error?.let { ErrorLine(it) }

        when (ui.step) {
            Step.IDLE -> if (isController) {
                Section("Pindai undangan", "Arahkan kamera ke QR yang tampil di HP Client.")
                PrimaryButton(
                    text = if (ui.busy) "Memproses…" else "Pindai QR",
                    enabled = !ui.busy,
                ) { scanQr(context, vm::acceptOffer, vm::showError) }
                PasteBlock("Pakai kode teks", "Tempel kode undangan", "Sambungkan", vm::acceptOffer)
            } else {
                ClientStartSection(vm, ui.busy)
            }

            Step.SHOW_OFFER -> {
                Section("Pindai dari Controller", "Controller memindai QR ini untuk menerima undangan.")
                QrBlock(ui.qr, ui.payload) { clipboard.setText(AnnotatedString(it)) }
                HorizontalDivider(color = NexusColors.Line)
                Section("Lalu pindai jawaban", "Setelah Controller menampilkan QR jawaban, pindai dari sini.")
                PrimaryButton(text = "Pindai QR jawaban", enabled = !ui.busy) {
                    scanQr(context, vm::acceptAnswer, vm::showError)
                }
                PasteBlock("Pakai kode teks", "Tempel kode jawaban", "Terapkan", vm::acceptAnswer)
            }

            Step.SHOW_ANSWER -> {
                Section("Tunjukkan ke Client", "Pindai QR jawaban ini dari HP Client untuk menyelesaikan koneksi.")
                QrBlock(ui.qr, ui.payload) { clipboard.setText(AnnotatedString(it)) }
            }

            Step.CONNECTED -> if (isController) {
                ControllerPanel(
                    remoteVideo = ui.remoteVideo,
                    screenSize = ui.remoteScreenSize,
                    rttMs = ui.rttMs,
                    onPing = vm::ping,
                    onTap = vm::sendTap,
                    onSwipe = vm::sendSwipe,
                    onKey = vm::sendKey,
                )
            } else {
                ClientConnectedPanel(rttMs = ui.rttMs, log = ui.log, onPing = vm::ping)
            }
        }

        if (ui.step == Step.IDLE) {
            Text(
                if (IceConfig.hasTurn) "Relay TURN aktif untuk jaringan berbeda."
                else "Tanpa TURN: beda jaringan bisa gagal pada NAT yang ketat.",
                style = MaterialTheme.typography.bodySmall,
                color = NexusColors.Muted,
            )
        } else {
            TextButton(onClick = vm::reset) {
                Text(if (ui.step == Step.CONNECTED) "Putuskan" else "Ulangi dari awal", color = NexusColors.Muted)
            }
        }
    }
}

// ------------------------------------------------------------------ alur mulai Client

@Composable
private fun ClientStartSection(vm: PairingViewModel, busy: Boolean) {
    val context = LocalContext.current
    var accessibilityReady by remember { mutableStateOf(NexusAccessibilityService.isEnabledInSettings(context)) }

    LaunchedEffect(Unit) {
        NexusAccessibilityService.ready.collect { accessibilityReady = it || NexusAccessibilityService.isEnabledInSettings(context) }
    }

    val projectionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (result.resultCode == android.app.Activity.RESULT_OK && data != null) {
            vm.beginScreenShare(context, result.resultCode, data)
        } else {
            vm.showError("Izin rekam layar ditolak")
        }
    }

    if (!accessibilityReady) {
        Section(
            "Aktifkan Layanan Aksesibilitas",
            "Diperlukan agar Controller bisa mengetuk dan menggeser layar perangkat ini. " +
                "Cari \"NEXUS Client\" di daftar, lalu aktifkan. Untuk APK sideload, pilih " +
                "\"Izinkan pengaturan terbatas\" bila diminta.",
        )
        PrimaryButton(text = "Buka Pengaturan Aksesibilitas") {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
    } else {
        Section(
            "Mulai berbagi layar & kontrol",
            "Android akan meminta persetujuan rekam layar setiap sesi; notifikasi berbagi layar akan tetap tampil selama berlangsung.",
        )
        PrimaryButton(text = if (busy) "Menyiapkan…" else "Minta izin rekam layar", enabled = !busy) {
            val manager = context.getSystemService(MediaProjectionManager::class.java)
            projectionLauncher.launch(manager.createScreenCaptureIntent())
        }
    }
}

// ------------------------------------------------------------------ panel setelah terhubung

@Composable
private fun ControllerPanel(
    remoteVideo: org.webrtc.VideoTrack?,
    screenSize: Pair<Int, Int>?,
    rttMs: Long?,
    onPing: () -> Unit,
    onTap: (Float, Float) -> Unit,
    onSwipe: (Float, Float, Float, Float, Long) -> Unit,
    onKey: (GlobalKey) -> Unit,
) {
    val aspect = screenSize?.let { it.first.toFloat() / it.second.toFloat() } ?: (9f / 19.5f)
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Layar Client", style = MaterialTheme.typography.titleLarge)
        if (remoteVideo == null) {
            Text(
                "Menunggu video dari Client…",
                style = MaterialTheme.typography.bodyMedium,
                color = NexusColors.Muted,
            )
        } else {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Color.Black, RoundedCornerShape(16.dp))
                    .border(1.dp, NexusColors.Line, RoundedCornerShape(16.dp)),
            ) {
                RemoteScreenView(remoteVideo, aspect, onTap, onSwipe)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            NavButton("Back", Modifier.weight(1f)) { onKey(GlobalKey.BACK) }
            NavButton("Home", Modifier.weight(1f)) { onKey(GlobalKey.HOME) }
            NavButton("Recents", Modifier.weight(1f)) { onKey(GlobalKey.RECENTS) }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = onPing) { Text("Ukur latensi", color = NexusColors.Muted) }
            rttMs?.let { Text("$it ms", style = MaterialTheme.typography.bodySmall, color = NexusColors.Muted) }
        }
    }
}

@Composable
private fun NavButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, NexusColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexusColors.Ink),
        modifier = modifier.height(46.dp),
    ) { Text(label) }
}

@Composable
private fun ClientConnectedPanel(rttMs: Long?, log: List<String>, onPing: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sedang dikendalikan", style = MaterialTheme.typography.headlineLarge, color = NexusColors.Accent)
            Text(
                "Layar dan input perangkat ini dapat diakses dari Controller yang terhubung. " +
                    "Lihat notifikasi berbagi layar untuk menghentikannya kapan saja.",
                style = MaterialTheme.typography.bodyMedium,
                color = NexusColors.Muted,
            )
        }
        Column {
            Text("Latensi", style = MaterialTheme.typography.labelMedium, color = NexusColors.Muted)
            Text(rttMs?.let { "$it ms" } ?: "—", style = MaterialTheme.typography.headlineLarge)
        }
        PrimaryButton(text = "Ukur latensi") { onPing() }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NexusColors.Line, RoundedCornerShape(12.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (log.isEmpty()) {
                Text("Belum ada aktivitas", style = MaterialTheme.typography.bodySmall, color = NexusColors.Muted)
            }
            log.forEach { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
        }
    }
}

// ------------------------------------------------------------------ komponen umum

@Composable
private fun Header(isController: Boolean, link: LinkState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column {
            Text(
                "NEXUS",
                style = MaterialTheme.typography.labelLarge,
                color = NexusColors.Accent,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
            )
            Text(if (isController) "Controller" else "Client", style = MaterialTheme.typography.headlineMedium)
        }
        StatusChip(link)
    }
}

@Composable
private fun StatusChip(state: LinkState) {
    val (label, color) = when (state) {
        LinkState.IDLE -> "Siaga" to NexusColors.Muted
        LinkState.GATHERING -> "Menyiapkan" to NexusColors.Warn
        LinkState.WAITING -> "Menunggu" to NexusColors.Warn
        LinkState.CONNECTING -> "Menyambung" to NexusColors.Warn
        LinkState.CONNECTED -> "Terhubung" to NexusColors.Accent
        LinkState.FAILED -> "Terputus" to NexusColors.Danger
        LinkState.CLOSED -> "Ditutup" to NexusColors.Muted
    }
    Row(
        modifier = Modifier
            .border(1.dp, NexusColors.Line, RoundedCornerShape(50))
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun Stepper(current: Int) {
    val labels = listOf("Undangan", "Saling pindai", "Terhubung")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(
                            if (index <= current) NexusColors.Accent else NexusColors.Line,
                            RoundedCornerShape(2.dp),
                        )
                )
                Text(
                    "${index + 1}  $label",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (index == current) NexusColors.Ink else NexusColors.Muted,
                )
            }
        }
    }
}

@Composable
private fun Section(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = NexusColors.Muted)
    }
}

@Composable
private fun ErrorLine(message: String) {
    Text(
        message,
        color = NexusColors.Danger,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier
            .fillMaxWidth()
            .background(NexusColors.Danger.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
            .padding(12.dp),
    )
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().height(52.dp),
    ) { Text(text, fontWeight = FontWeight.SemiBold) }
}

@Composable
private fun SecondaryButton(text: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, NexusColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = NexusColors.Ink),
        modifier = Modifier.fillMaxWidth().height(48.dp),
    ) { Text(text) }
}

@Composable
private fun QrBlock(qr: Bitmap?, payload: String?, onCopy: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        qr?.let {
            Box(
                Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(20.dp)).padding(14.dp)
            ) {
                Image(
                    bitmap = it.asImageBitmap(),
                    contentDescription = "QR pairing",
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                )
            }
        }
        payload?.let { SecondaryButton("Salin kode teks") { onCopy(it) } }
    }
}

@Composable
private fun PasteBlock(toggleLabel: String, fieldLabel: String, action: String, onSubmit: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var text by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = { open = !open }) {
            Text(if (open) "Sembunyikan kode teks" else toggleLabel, color = NexusColors.Muted)
        }
        if (open) {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                label = { Text(fieldLabel) },
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NexusColors.Accent,
                    unfocusedBorderColor = NexusColors.Line,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
            PrimaryButton(text = action, enabled = text.isNotBlank()) { onSubmit(text) }
        }
    }
}
