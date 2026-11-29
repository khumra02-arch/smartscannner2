package com.smartscan.print

import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.File

private tailrec fun Context.componentActivity(): ComponentActivity? = when (this) {
    is ComponentActivity -> this
    is ContextWrapper -> baseContext.componentActivity()
    else -> null
}

/**
 * In-app scanner camera (CameraX). Take as many pages as you like, then press Done:
 * every shot goes through the same automatic crop / deskew / clean-up pipeline and becomes one PDF.
 */
@Composable
fun CameraScreen(vm: AppViewModel, onDone: (List<Uri>) -> Unit, onCancel: () -> Unit, onGallery: () -> Unit) {
    val ctx = LocalContext.current
    val owner = remember { ctx.componentActivity() }
    val shots = remember { mutableStateListOf<File>() }
    var torch by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val capture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build() }
    val previewView = remember { PreviewView(ctx).apply { scaleType = PreviewView.ScaleType.FIT_CENTER } }

    DisposableEffect(owner) {
        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            try {
                val provider = future.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                provider.unbindAll()
                if (owner != null) {
                    camera = provider.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, capture)
                }
            } catch (e: Exception) {
                vm.message = "Camera error: ${e.message}"
            }
        }, ContextCompat.getMainExecutor(ctx))
        onDispose { runCatching { future.get().unbindAll() } }
    }
    LaunchedEffect(torch, camera) { camera?.cameraControl?.enableTorch(torch) }

    fun take() {
        if (capturing) return
        capturing = true
        val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
        val f = File(dir, "shot_${System.currentTimeMillis()}.jpg")
        capture.takePicture(
            ImageCapture.OutputFileOptions.Builder(f).build(),
            ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { shots += f; capturing = false }
                override fun onError(exception: ImageCaptureException) {
                    capturing = false
                    vm.message = "Could not take the photo."
                }
            }
        )
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView({ previewView }, Modifier.fillMaxSize())
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onCancel) { Icon(Icons.Rounded.Close, "Close", tint = Color.White) }
            Surface(shape = RoundedCornerShape(16.dp), color = Color(0x66000000)) {
                Text(
                    if (vm.cameraAppend) "Adding pages" else "Scan document",
                    color = Color.White, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
            IconButton({ torch = !torch }) {
                Icon(if (torch) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff, "Light", tint = if (torch) Color(0xFFFFD54F) else Color.White)
            }
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                if (shots.isEmpty()) "Place the page flat and fill the frame"
                else "${shots.size} page(s) captured - take more or tap the check",
                color = Color.White, fontSize = 13.sp
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onGallery, Modifier.size(52.dp)) { Icon(Icons.Rounded.PhotoLibrary, "Gallery", tint = Color.White, modifier = Modifier.size(30.dp)) }
                Box(
                    Modifier.size(78.dp).clip(CircleShape).background(if (capturing) Color.Gray else Color.White)
                        .clickable(enabled = !capturing) { take() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(62.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
                }
                Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
                    if (shots.isNotEmpty()) {
                        Surface(
                            onClick = {
                                val uris = shots.map { FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", it) }
                                onDone(uris)
                            },
                            shape = CircleShape, color = MaterialTheme.colorScheme.primary, modifier = Modifier.size(52.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(Icons.Rounded.Check, "Done", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
                            }
                        }
                        Surface(shape = CircleShape, color = Color.White, modifier = Modifier.align(Alignment.TopEnd).size(20.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text("${shots.size}", fontSize = 11.sp, color = Color.Black) }
                        }
                    }
                }
            }
        }
    }
}
