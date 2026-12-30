package id.zanqy.tetangga

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider

class MainActivity : ComponentActivity() {
    private lateinit var vm: TetanggaViewModel

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        vm = ViewModelProvider(this)[TetanggaViewModel::class.java]
        handleShareIntent(intent)
        setContent {
            TetanggaTheme {
                GlassBackground {
                    TetanggaApp(vm = vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (::vm.isInitialized) handleShareIntent(intent)
    }

    private fun handleShareIntent(intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_SEND_MULTIPLE) {
            val uris: List<Uri> = if (Build.VERSION.SDK_INT >= 33) {
                intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
            } else {
                @Suppress("DEPRECATION")
                (intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            }
            if (uris.isNotEmpty()) {
                val label = resolveDisplayName(this, uris.first())
                vm.prepareShare(PendingShare(uris = uris, label = if (uris.size > 1) "$label +${uris.size - 1}" else label))
            }
            intent.action = null
            return
        }
        if (action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        val uri = if (Build.VERSION.SDK_INT >= 33) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri
        }
        if (text != null || uri != null) {
            val label = uri?.let { resolveDisplayName(this, it) }
            vm.prepareShare(PendingShare(text = text, uris = listOfNotNull(uri), label = label))
        }
        intent.action = null
    }

    private fun resolveDisplayName(ctx: android.content.Context, uri: Uri): String? {
        return try {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        } catch (e: Exception) {
            null
        } ?: uri.lastPathSegment
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TetanggaApp(vm: TetanggaViewModel) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }
    val selectedPeers = remember { mutableStateListOf<String>() }
    var showTextDialog by remember { mutableStateOf(false) }
    var showChooser by remember { mutableStateOf(false) }
    var textDraft by remember { mutableStateOf("") }
    var nameDraft by remember { mutableStateOf(vm.deviceName) }

    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            val targets = selectedPeers.toList()
            selectedPeers.clear()
            if (targets.isNotEmpty()) vm.sendFiles(uris, targets)
            else showChooser = true
        }
    }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    LaunchedEffect(Unit) {
        vm.start()
        val needed = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        if (Build.VERSION.SDK_INT <= 32 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 31) {
            needed.addAll(listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_ADVERTISE
            ))
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) != PackageManager.PERMISSION_GRANTED
        ) needed.add(Manifest.permission.NEARBY_WIFI_DEVICES)
        if (needed.isNotEmpty()) permissions.launch(needed.toTypedArray())
    }

    LaunchedEffect(vm.pendingShare) {
        val share = vm.pendingShare
        if (share != null) {
            val paired = vm.pairedOnline()
            if (paired.size == 1) {
                // Tandai perangkat -> langsung kirim tanpa memilih ulang
                vm.sendFromShare(listOf(paired.first().id)) { }
            } else {
                selectedPeers.clear()
                showChooser = true
            }
        }
    }

    LaunchedEffect(showChooser, vm.peers.size) {
        if (showChooser && selectedPeers.isEmpty() && vm.peers.size == 1) {
            selectedPeers.add(vm.peers.first().id)
        }
    }

    LaunchedEffect(vm.snackbar) {
        vm.snackbar?.let {
            snackbarHostState.showSnackbar(it)
            vm.dismissSnackbar()
        }
    }

    if (vm.sessionVisible && vm.session != null) {
        TransferSessionScreen(vm)
        return
    }

    Scaffold(
        containerColor = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = Palette.OnSurface,
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(end = if (tab == 0) 96.dp else 0.dp)
            ) { data ->
                androidx.compose.material3.Snackbar(
                    snackbarData = data,
                    containerColor = Palette.DialogSurface,
                    contentColor = androidx.compose.ui.graphics.Color.White,
                    shape = RoundedCornerShape(16.dp)
                )
            }
        },
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = androidx.compose.ui.graphics.Color.Transparent,
                    titleContentColor = androidx.compose.ui.graphics.Color.White,
                    actionIconContentColor = androidx.compose.ui.graphics.Color.White
                ),
                title = {
                    Column {
                        Text("TETANGGA", fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            letterSpacing = 2.sp, color = androidx.compose.ui.graphics.Color(0xCCFFFFFF))
                        Text(
                            listOf("Perangkat", "Ruangan", "Berkas", "Transfer", "Pengaturan")
                                .getOrElse(tab) { "Perangkat" },
                            fontWeight = FontWeight.Bold, fontSize = 24.sp
                        )
                        Text("Kamu: ${vm.deviceName}", fontSize = 12.sp, color = androidx.compose.ui.graphics.Color(0xCCFFFFFF))
                    }
                }
            )
        },
        floatingActionButton = {
            if (tab == 0 && vm.transfer == null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        val paired = vm.pairedOnline()
                        if (paired.size == 1) {
                            selectedPeers.clear()
                            selectedPeers.add(paired.first().id)
                            pickFiles.launch(arrayOf("*/*"))
                        } else {
                            selectedPeers.clear()
                            showChooser = true
                        }
                    },
                    containerColor = Palette.Primary,
                    contentColor = Palette.PrimaryDark,
                    icon = { Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null) },
                    text = { Text("Kirim") }
                )
            }
        },
        bottomBar = {
            NavigationBar(containerColor = androidx.compose.ui.graphics.Color(0x1FFFFFFF), tonalElevation = 0.dp) {
                val items = listOf(
                    Triple(0, "Perangkat", Icons.Filled.Home),
                    Triple(1, "Ruangan", Icons.Filled.Email),
                    Triple(2, "Berkas", Icons.Filled.List),
                    Triple(3, "Transfer", Icons.AutoMirrored.Filled.Send),
                    Triple(4, "Pengaturan", Icons.Filled.Settings)
                )
                for ((id, label, icon) in items) {
                    NavigationBarItem(
                        selected = tab == id,
                        onClick = { tab = id },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, maxLines = 1) },
                        colors = androidx.compose.material3.NavigationBarItemDefaults.colors(
                            selectedIconColor = androidx.compose.ui.graphics.Color.White,
                            selectedTextColor = androidx.compose.ui.graphics.Color.White,
                            indicatorColor = Palette.PrimaryTint,
                            unselectedIconColor = Palette.Muted,
                            unselectedTextColor = Palette.Muted
                        )
                    )
                }
            }
        }
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                0 -> DevicesTab(
                    vm = vm,
                    onPickFilesFor = { peerId ->
                        selectedPeers.clear()
                        selectedPeers.add(peerId)
                        pickFiles.launch(arrayOf("*/*"))
                    },
                    onSendTextFor = { peerId ->
                        selectedPeers.clear()
                        selectedPeers.add(peerId)
                        textDraft = ""
                        showTextDialog = true
                    },
                    onStartFlash = { vm.startFlash() },
                    onStopFlash = { vm.stopFlash() }
                )
                1 -> RoomTab(vm = vm)
                2 -> FilesTab(vm = vm, context = context, onGoDevices = { tab = 0 })
                3 -> TransferTab(vm = vm)
                4 -> SettingsTab(vm = vm, nameDraft = nameDraft, onNameDraft = { nameDraft = it })
            }
        }
    }

    // Permintaan masuk (muncul di tab mana pun)
    IncomingRequestDialog(vm)

    // Progres transfer keluar / penerimaan (overlay bawah, tidak menutup status)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = vm.transfer != null || vm.receivingLabel != null) {
            Card(
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(12.dp),
                colors = CardDefaults.cardColors(containerColor = Palette.DialogSurface),
                elevation = CardDefaults.cardElevation(defaultElevation = 8.dp)
            ) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                val tr = vm.transfer
                if (tr != null) {
                    Text("Mengirim (${tr.index}/${tr.total})", fontWeight = FontWeight.SemiBold)
                    Text(tr.label, fontSize = 13.sp, color = Palette.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(8.dp))
                    val fraction = if (tr.globalTotalBytes > 0)
                        (tr.globalSentBytes.toFloat() / tr.globalTotalBytes).coerceIn(0f, 1f)
                    else 0f
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${formatBytes(tr.globalSentBytes)} / ${formatBytes(tr.globalTotalBytes)} (%.0f%%)".format(fraction * 100),
                            fontSize = 12.sp, color = Palette.Muted)
                        TextButton(onClick = { vm.cancelTransfer() }) { Text("Batal") }
                    }
                    if (tr.waitingConfirm) {
                        Text("Menunggu konfirmasi penerima…", fontSize = 11.sp, color = Palette.Warning)
                    }
                } else {
                    Text(vm.receivingLabel ?: "Menerima…", fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }
        }
    }

    // Dialog kirim teks
    if (showTextDialog) {
        TextSendDialog(
            peers = vm.peers.toList(),
            selected = selectedPeers.toList(),
            draft = textDraft,
            onDraft = { textDraft = it },
            onToggle = { id ->
                if (selectedPeers.contains(id)) selectedPeers.remove(id) else selectedPeers.add(id)
            },
            onDismiss = { showTextDialog = false },
            onSend = {
                vm.sendText(textDraft, selectedPeers.toList())
                selectedPeers.clear()
                textDraft = ""
                showTextDialog = false
            }
        )
    }

    // Dialog pilih perangkat (FAB / share dari aplikasi lain)
    if (showChooser) {
        ChooserDialog(
            vm = vm,
            selected = selectedPeers.toList(),
            onToggle = { id ->
                if (selectedPeers.contains(id)) selectedPeers.remove(id) else selectedPeers.add(id)
            },
            onDismiss = {
                showChooser = false
                vm.clearShare()
                selectedPeers.clear()
            },
            onPickFiles = {
                pickFiles.launch(arrayOf("*/*"))
                showChooser = false
                vm.clearShare()
            },
            onSendText = {
                showChooser = false
                vm.clearShare()
                textDraft = ""
                showTextDialog = true
            },
            onSendShareNow = {
                val targets = selectedPeers.toList()
                showChooser = false
                selectedPeers.clear()
                vm.sendFromShare(targets) { }
            }
        )
    }
}

@Composable
private fun TextSendDialog(
    peers: List<Peer>,
    selected: List<String>,
    draft: String,
    onDraft: (String) -> Unit,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onSend: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Kirim teks / tautan") },
        text = {
            Column {
                OutlinedTextField(
                    value = draft, onValueChange = onDraft,
                    label = { Text("Pesan atau tautan") },
                    minLines = 3, maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text("Kirim ke:", fontSize = 13.sp, color = Palette.Muted)
                Spacer(Modifier.height(6.dp))
                if (peers.isEmpty()) {
                    Text("Belum ada perangkat lain di Wi-Fi ini.", fontSize = 13.sp, color = Palette.Warning)
                } else {
                    peers.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = selected.contains(p.id), onCheckedChange = { onToggle(p.id) })
                            Text("${p.name} (${p.model})", fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(enabled = draft.isNotBlank() && selected.isNotEmpty(), onClick = onSend) { Text("Kirim") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } }
    )
}

@Composable
private fun ChooserDialog(
    vm: TetanggaViewModel,
    selected: List<String>,
    onToggle: (String) -> Unit,
    onDismiss: () -> Unit,
    onPickFiles: () -> Unit,
    onSendText: () -> Unit,
    onSendShareNow: () -> Unit
) {
    val share = vm.pendingShare
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (share != null) "Bagikan ke perangkat" else "Kirim ke perangkat mana?") },
        text = {
            Column {
                if (share != null) {
                    val preview = share.label
                        ?: share.text
                        ?: share.uris.firstOrNull()?.toString()?.substringAfterLast('/')
                        ?: "Berkas"
                    Text(preview.take(120), fontSize = 13.sp, color = Palette.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                }
                if (vm.peers.isEmpty()) {
                    Text(
                        "Belum ada perangkat tetangga. Pastikan Tetangga juga terbuka di perangkat lain pada Wi-Fi yang sama, lalu tekan Segarkan.",
                        fontSize = 14.sp, color = Palette.Warning
                    )
                } else {
                    vm.peers.forEach { p ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = selected.contains(p.id), onCheckedChange = { onToggle(p.id) })
                            Column {
                                Text(p.name, fontWeight = FontWeight.Medium)
                                Text("${p.model} · ${p.ip}", fontSize = 12.sp, color = Palette.Muted)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when {
                share != null -> Button(enabled = selected.isNotEmpty(), onClick = onSendShareNow) { Text("Kirim sekarang") }
                else -> Button(enabled = selected.isNotEmpty(), onClick = onPickFiles) { Text("Pilih file") }
            }
        },
        dismissButton = {
            Row {
                if (share == null) {
                    TextButton(enabled = selected.isNotEmpty(), onClick = onSendText) { Text("Ketik teks") }
                }
                TextButton(onClick = onDismiss) { Text("Batal") }
            }
        }
    )
}

@Composable
fun IncomingRequestDialog(vm: TetanggaViewModel) {
    vm.incoming?.let { req ->
        AlertDialog(
            onDismissRequest = { },
            icon = { Icon(Icons.Filled.Refresh, contentDescription = null, tint = Palette.Primary) },
            title = { Text("Kiriman dari ${req.fromName}") },
            text = {
                Column {
                    Text("${req.fileName}", fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (req.batchTotal > 1) {
                        Text("Berkas ${req.batchIndex + 1} dari ${req.batchTotal}", fontSize = 12.sp, color = Palette.Muted)
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (req.kind == "text") "Pesan teks · ${formatBytes(req.sizeBytes)}"
                        else "${req.mime} · ${formatBytes(req.sizeBytes)}",
                        fontSize = 13.sp, color = Palette.Muted
                    )
                    if (req.kind == "text") {
                        Spacer(Modifier.height(8.dp))
                        Text(req.text ?: "", maxLines = 6, overflow = TextOverflow.Ellipsis, fontSize = 14.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { vm.decideIncoming(true) }) { Text("Terima") }
            },
            dismissButton = {
                TextButton(onClick = { vm.decideIncoming(false) }) { Text("Tolak") }
            }
        )
    }
}

fun openReceivedFile(context: Context, uriString: String) {
    try {
        val uri = Uri.parse(uriString)
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull() ?: "*/*"
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Buka berkas dengan"))
    } catch (e: Exception) {
        Toast.makeText(context, "Tidak ada aplikasi untuk membuka berkas ini", Toast.LENGTH_SHORT).show()
    }
}
