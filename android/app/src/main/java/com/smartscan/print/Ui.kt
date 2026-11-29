@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartscan.print

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun pdfUri(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

@Composable
fun AppRoot(vm: AppViewModel) {
    val ctx = LocalContext.current
    val snack = remember { SnackbarHostState() }

    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.ingest(it) }
    val pickMore = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.ingest(it, append = true) }
    var camUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) camUri?.let { vm.ingest(listOf(it)) }
    }
    val saveAs = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val f = vm.pdfFile
        if (uri != null && f != null) {
            runCatching { ctx.contentResolver.openOutputStream(uri)?.use { o -> f.inputStream().use { it.copyTo(o) } } }
                .onSuccess { vm.message = "PDF saved." }
                .onFailure { vm.message = "Could not save the PDF." }
        }
    }

    fun launchCamera() {
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
        val u = pdfUri(ctx, f)
        camUri = u
        try { camera.launch(u) } catch (e: ActivityNotFoundException) { vm.message = "No camera app found." }
    }

    val camPerm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) vm.go(Screen.CAMERA) else { vm.message = "Camera permission denied: using the phone's camera app."; launchCamera() }
    }
    fun openCamera(append: Boolean) {
        vm.cameraAppend = append
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) vm.go(Screen.CAMERA)
        else camPerm.launch(Manifest.permission.CAMERA)
    }

    fun shareImages(files: List<File>) {
        val send = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
            type = "image/jpeg"
            putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(files.map { pdfUri(ctx, it) }))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share pictures"))
    }

    fun share(f: File) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, pdfUri(ctx, f))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "Share PDF"))
    }

    fun view(f: File) {
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(pdfUri(ctx, f), "application/pdf")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { ctx.startActivity(i) } catch (e: ActivityNotFoundException) { vm.message = "No PDF viewer installed." }
    }

    LaunchedEffect(vm.message) {
        vm.message?.let { snack.showSnackbar(it); vm.message = null }
    }
    BackHandler(enabled = vm.screen != Screen.HOME) {
        vm.go(if ((vm.screen == Screen.PRINT || vm.screen == Screen.CAMERA) && vm.pages.isNotEmpty()) Screen.REVIEW else Screen.HOME)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            if (vm.screen == Screen.HOME || vm.screen == Screen.RECENTS || vm.screen == Screen.SETTINGS) {
                BottomBar(
                    vm.screen,
                    onHome = { vm.go(Screen.HOME) }, onDocs = { vm.go(Screen.RECENTS) },
                    onScan = { openCamera(false) }, onSettings = { vm.go(Screen.SETTINGS) }
                )
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (vm.screen) {
                Screen.HOME -> HomeScreen(
                    vm,
                    onCamera = { openCamera(false) },
                    onImage = { pickImages.launch(arrayOf("image/*")) },
                    onPdf = { pickImages.launch(arrayOf("application/pdf")) },
                    onShortcut = { mode -> vm.forcedMode = mode; pickImages.launch(arrayOf("image/*", "application/pdf")) },
                    onPrintDoc = { vm.printWhenReady = true; pickImages.launch(arrayOf("image/*", "application/pdf")) },
                    onSeeAll = { vm.go(Screen.RECENTS) },
                    onOpen = { view(File(it.pdf)) }
                )
                Screen.REVIEW -> ReviewScreen(
                    vm,
                    onAddMore = { pickMore.launch(arrayOf("image/*", "application/pdf")) },
                    onCameraMore = { openCamera(true) },
                    onShareImages = { vm.exportImages { shareImages(it) } },
                    onSave = { saveAs.launch("${vm.documentName()}.pdf") },
                    onShare = { vm.pdfFile?.let { share(it) } }
                )
                Screen.CAMERA -> CameraScreen(
                    vm,
                    onDone = { uris -> vm.ingest(uris, append = vm.cameraAppend && vm.pages.isNotEmpty()) },
                    onCancel = { vm.go(if (vm.pages.isNotEmpty()) Screen.REVIEW else Screen.HOME) },
                    onGallery = {
                        if (vm.cameraAppend && vm.pages.isNotEmpty()) pickMore.launch(arrayOf("image/*"))
                        else pickImages.launch(arrayOf("image/*"))
                    }
                )
                Screen.PRINT -> PrintScreen(vm)
                Screen.RECENTS -> DocumentsScreen(vm, onView = { view(File(it.pdf)) }, onShare = { share(File(it.pdf)) })
                Screen.SETTINGS -> SettingsScreen(vm)
            }
        }
    }
}

@Composable
private fun PrintScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val file = vm.pdfFile
    val previews by produceState<List<Bitmap>>(emptyList(), file) {
        value = withContext(Dispatchers.IO) {
            file?.let { runCatching { Pipeline.renderPdf(it, 700) }.getOrDefault(emptyList()) } ?: emptyList()
        }
    }
    var landscape by remember(previews) { mutableStateOf(previews.firstOrNull()?.let { it.width > it.height } ?: false) }
    var duplex by remember { mutableIntStateOf(0) }
    var mono by remember(file) { mutableStateOf(vm.pdfMonochrome) }
    var paper by remember { mutableIntStateOf(vm.prefs.paper) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TopBar("Print") { vm.go(if (vm.pages.isNotEmpty()) Screen.REVIEW else Screen.HOME) }
        Text("Preview (${vm.pdfPages} page${if (vm.pdfPages == 1) "" else "s"})", fontWeight = FontWeight.SemiBold)
        if (previews.isEmpty()) CircularProgressIndicator()
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(previews) { b ->
                Image(b.asImageBitmap(), "page", Modifier.height(280.dp).background(Color.White), contentScale = ContentScale.Fit)
            }
        }
        Text("Paper size", fontWeight = FontWeight.SemiBold)
        ChipRow(PAPER_NAMES, paper) { paper = it }
        Text("Orientation", fontWeight = FontWeight.SemiBold)
        ChipRow(listOf("Portrait", "Landscape"), if (landscape) 1 else 0) { landscape = it == 1 }
        Text("Sides", fontWeight = FontWeight.SemiBold)
        ChipRow(listOf("Single-sided", "Duplex (long edge)", "Duplex (short edge)"), duplex) { duplex = it }
        Text("Colour", fontWeight = FontWeight.SemiBold)
        ChipRow(listOf("Black & white", "Colour"), if (mono) 0 else 1) { mono = it == 0 }
        Text(
            "Pages are scaled to fit the paper without stretching (margin ${vm.prefs.marginMm} mm, change it in Settings). " +
                "Next you choose the printer and number of copies in the Android print window. " +
                "Wi-Fi, Bluetooth and USB printers appear there when a print service for them is installed.",
            fontSize = 13.sp, color = Color(0xFF475569)
        )
        Button(
            {
                val act = ctx.findActivity()
                if (file != null && act != null) {
                    PrintHelper.print(act, file, vm.documentName(), vm.pdfPages, paper, vm.prefs.customW, vm.prefs.customH, landscape, duplex, mono)
                }
            },
            Modifier.fillMaxWidth().height(54.dp), enabled = file != null
        ) { Text("Print", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
    }
}
