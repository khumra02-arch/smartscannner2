@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartscan.print

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Eco
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FilterBAndW
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

// ---------------------------------------------------------------- theme

private val Teal = Color(0xFF0E9F8E)

@Composable
fun SmartScanTheme(content: @Composable () -> Unit) {
    val scheme = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFF3DD6C0), onPrimary = Color(0xFF00201B),
        background = Color(0xFF0F1715), surface = Color(0xFF16201E), surfaceVariant = Color(0xFF22302D),
        onSurface = Color(0xFFE3ECE9), onSurfaceVariant = Color(0xFF9FB3AE),
        primaryContainer = Color(0xFF0B3D36), onPrimaryContainer = Color(0xFFA6F0E2)
    ) else lightColorScheme(
        primary = Teal, onPrimary = Color.White,
        background = Color(0xFFF5F8F7), surface = Color.White, surfaceVariant = Color(0xFFEAF1EF),
        onSurface = Color(0xFF14201D), onSurfaceVariant = Color(0xFF5B6B67),
        primaryContainer = Color(0xFFD7F3EE), onPrimaryContainer = Color(0xFF00403A)
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

internal val MODE_CHIPS = listOf(
    Triple(Native.MODE_AUTO, "Auto", Icons.Rounded.AutoFixHigh),
    Triple(Native.MODE_ORIGINAL, "Original", Icons.Rounded.Image),
    Triple(Native.MODE_MAGIC, "Magic Color", Icons.Rounded.Palette),
    Triple(Native.MODE_GRAY, "Grayscale", Icons.Rounded.Contrast),
    Triple(Native.MODE_BW, "B&W", Icons.Rounded.FilterBAndW),
    Triple(Native.MODE_SAVER, "Toner saver", Icons.Rounded.Eco)
)

// ---------------------------------------------------------------- shared pieces

@Composable
internal fun TopBar(title: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun ChipRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEachIndexed { i, n -> FilterChip(selected == i, { onSelect(i) }, { Text(n) }) }
    }
}

@Composable
private fun Muted(text: String, size: Int = 13, modifier: Modifier = Modifier) {
    Text(text, fontSize = size.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun BottomBar(current: Screen, onHome: () -> Unit, onDocs: () -> Unit, onScan: () -> Unit, onSettings: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surface, shadowElevation = 12.dp) {
        Row(Modifier.fillMaxWidth().height(68.dp), verticalAlignment = Alignment.CenterVertically) {
            NavItem(Icons.Rounded.Home, "Home", current == Screen.HOME, Modifier.weight(1f), onHome)
            NavItem(Icons.Rounded.Description, "Documents", current == Screen.RECENTS, Modifier.weight(1f), onDocs)
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Surface(
                    onClick = onScan, shape = CircleShape, color = MaterialTheme.colorScheme.primary,
                    shadowElevation = 6.dp, modifier = Modifier.size(58.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.CameraAlt, "Scan", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(28.dp))
                    }
                }
            }
            NavItem(Icons.Rounded.Settings, "Settings", current == Screen.SETTINGS, Modifier.weight(1f), onSettings)
        }
    }
}

@Composable
private fun NavItem(icon: ImageVector, label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.clickable(onClick = onClick).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(26.dp))
        Text(label, fontSize = 11.sp, color = tint, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

private val thumbCache = HashMap<String, Bitmap>()

@Composable
private fun DocThumb(e: DocEntry, modifier: Modifier) {
    val key = e.pdf + File(e.pdf).lastModified()
    val bmp by produceState<Bitmap?>(thumbCache[key], key) {
        if (value == null) {
            val r = withContext(Dispatchers.IO) { Pipeline.renderFirstPage(File(e.pdf), 320) }
            if (r != null) thumbCache[key] = r
            value = r
        }
    }
    Box(modifier.background(Color.White), contentAlignment = Alignment.Center) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), e.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.TopCenter)
        else Icon(Icons.Rounded.PictureAsPdf, null, tint = Color(0xFFB0BEC5), modifier = Modifier.size(36.dp))
    }
}

@Composable
private fun EmptyState(text: String) {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) { Icon(Icons.Rounded.Description, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp)) }
        Spacer(Modifier.height(12.dp))
        Muted(text, 14)
    }
}

// ---------------------------------------------------------------- home

@Composable
fun HomeScreen(
    vm: AppViewModel, onCamera: () -> Unit, onImage: () -> Unit, onPdf: () -> Unit,
    onShortcut: (Int) -> Unit, onPrintDoc: () -> Unit, onSeeAll: () -> Unit, onOpen: (DocEntry) -> Unit
) {
    LaunchedEffect(Unit) { vm.refreshRecents() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.CameraAlt, null, tint = MaterialTheme.colorScheme.onPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Smart Scan", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                Muted("Offline scanner - private, no account", 12)
            }
        }
        Surface(onClick = onSeeAll, shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(10.dp))
                Muted("Search documents", 15)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionTile(Icons.Rounded.CameraAlt, "Scan", "Camera", true, Modifier.weight(1f), onCamera)
            ActionTile(Icons.Rounded.PhotoLibrary, "Import", "Photos and files", false, Modifier.weight(1f), onImage)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionTile(Icons.Rounded.PictureAsPdf, "Open PDF", "Scan pages of a PDF", false, Modifier.weight(1f), onPdf)
            ActionTile(Icons.Rounded.Print, "Print", "Pick a file to print", false, Modifier.weight(1f), onPrintDoc)
        }
        Text("Quick modes", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            QuickMode(Icons.Rounded.Palette, "Magic Color") { onShortcut(Native.MODE_MAGIC) }
            QuickMode(Icons.Rounded.FilterBAndW, "Smart B&W") { onShortcut(Native.MODE_BW) }
            QuickMode(Icons.Rounded.Eco, "Toner saver") { onShortcut(Native.MODE_SAVER) }
            QuickMode(Icons.Rounded.Contrast, "Grayscale") { onShortcut(Native.MODE_GRAY) }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Recent documents", fontWeight = FontWeight.SemiBold, fontSize = 16.sp, modifier = Modifier.weight(1f))
            TextButton(onSeeAll) { Text("See all") }
        }
        if (vm.recents.isEmpty()) EmptyState("No documents yet.\nTap the camera button to scan your first page.")
        else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(vm.recents.take(10)) { e ->
                Surface(
                    onClick = { onOpen(e) }, shape = RoundedCornerShape(14.dp), shadowElevation = 2.dp,
                    color = MaterialTheme.colorScheme.surface, modifier = Modifier.width(132.dp)
                ) {
                    Column {
                        DocThumb(e, Modifier.fillMaxWidth().height(156.dp))
                        Column(Modifier.padding(10.dp)) {
                            Text(e.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Muted("${e.pages} page(s)", 11)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionTile(icon: ImageVector, title: String, sub: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val bg = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface
    val fg = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Surface(onClick = onClick, shape = RoundedCornerShape(20.dp), color = bg, shadowElevation = 3.dp, modifier = modifier) {
        Column(Modifier.padding(16.dp).height(92.dp), verticalArrangement = Arrangement.SpaceBetween) {
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .background(if (primary) Color(0x33FFFFFF) else MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = if (primary) fg else MaterialTheme.colorScheme.primary) }
            Column {
                Text(title, color = fg, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(sub, color = fg.copy(alpha = 0.75f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun QuickMode(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.primaryContainer) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
    }
}

// ---------------------------------------------------------------- editor (review)

@Composable
fun ReviewScreen(
    vm: AppViewModel, onAddMore: () -> Unit, onCameraMore: () -> Unit, onSave: () -> Unit,
    onShare: () -> Unit, onShareImages: () -> Unit
) {
    var renaming by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var showOriginal by remember { mutableStateOf(false) }
    var paperDialog by remember { mutableStateOf(false) }
    var shareMenu by remember { mutableStateOf(false) }
    val p = vm.pages.getOrNull(vm.current)
    val ready = vm.pdfFile != null && !vm.busy

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton({ vm.go(Screen.HOME) }) { Icon(Icons.Rounded.Close, "Close") }
            Column(Modifier.weight(1f).clickable(enabled = ready) { newName = vm.documentName(); renaming = true }) {
                Text(vm.documentName(), fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Muted(vm.status, 12)
            }
            IconButton({ newName = vm.documentName(); renaming = true }, enabled = ready) { Icon(Icons.Rounded.Edit, "Rename") }
            IconButton({ paperDialog = true }) { Icon(Icons.Rounded.Description, "Paper size") }
        }
        if (vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth()) else Spacer(Modifier.height(4.dp))

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            val bmp = if (showOriginal) p?.before else p?.after
            if (p != null && p.failed) Text("This image could not be processed.", color = MaterialTheme.colorScheme.error)
            else if (bmp != null) Image(bmp.asImageBitmap(), "page", Modifier.fillMaxSize().padding(8.dp), contentScale = ContentScale.Fit)
            else CircularProgressIndicator()
            FilterChip(
                showOriginal, { showOriginal = !showOriginal }, { Text("Original") },
                modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)
            )
            if (vm.pages.size > 1) {
                Surface(
                    shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                    shadowElevation = 3.dp, modifier = Modifier.align(Alignment.BottomCenter).padding(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton({ if (vm.current > 0) vm.current-- }, enabled = vm.current > 0) { Icon(Icons.Rounded.ChevronLeft, "Previous") }
                        Text("${vm.current + 1} / ${vm.pages.size}", fontWeight = FontWeight.SemiBold)
                        IconButton({ if (vm.current < vm.pages.size - 1) vm.current++ }, enabled = vm.current < vm.pages.size - 1) {
                            Icon(Icons.Rounded.ChevronRight, "Next")
                        }
                    }
                }
            }
        }

        // filters
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            MODE_CHIPS.forEach { (m, name, icon) ->
                FilterTile(icon, name, vm.modeChoice == m) { if (!vm.busy) vm.changeMode(m) }
            }
        }
        if (p != null) {
            Muted("Applied: ${Pipeline.modeName(p.mode)}  -  recommended: ${Pipeline.modeName(p.recommended)}", 11, Modifier.padding(horizontal = 16.dp))
        }

        // tools
        Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            ToolButton(Icons.Rounded.RotateRight, "Rotate", !vm.busy && p != null) { vm.rotateCurrent() }
            ToolButton(Icons.Rounded.CameraAlt, "Add page", !vm.busy, onCameraMore)
            ToolButton(Icons.Rounded.PhotoLibrary, "Gallery", !vm.busy, onAddMore)
            if (vm.pages.size > 1) {
                ToolButton(Icons.Rounded.ChevronLeft, "Earlier", !vm.busy && vm.current > 0) { vm.movePage(-1) }
                ToolButton(Icons.Rounded.ChevronRight, "Later", !vm.busy && vm.current < vm.pages.size - 1) { vm.movePage(1) }
            }
            ToolButton(Icons.Rounded.Delete, "Delete", !vm.busy && p != null) { vm.removeCurrent() }
        }

        // actions
        Surface(shadowElevation = 10.dp, color = MaterialTheme.colorScheme.surface) {
            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onSave, Modifier.weight(1f), enabled = ready) {
                    Icon(Icons.Rounded.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Save")
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton({ shareMenu = true }, Modifier.fillMaxWidth(), enabled = ready) {
                        Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Share")
                    }
                    DropdownMenu(shareMenu, { shareMenu = false }) {
                        DropdownMenuItem({ Text("Share PDF") }, { shareMenu = false; onShare() }, leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, null) })
                        DropdownMenuItem({ Text("Share as pictures") }, { shareMenu = false; onShareImages() }, leadingIcon = { Icon(Icons.Rounded.Image, null) })
                    }
                }
                Button({ vm.go(Screen.PRINT) }, Modifier.weight(1f), enabled = ready) {
                    Icon(Icons.Rounded.Print, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Print")
                }
            }
        }
    }

    if (renaming) {
        AlertDialog(
            onDismissRequest = { renaming = false },
            title = { Text("Rename PDF") },
            text = { OutlinedTextField(newName, { newName = it }, singleLine = true, label = { Text("File name") }) },
            confirmButton = { TextButton({ vm.rename(newName); renaming = false }) { Text("Save") } },
            dismissButton = { TextButton({ renaming = false }) { Text("Cancel") } }
        )
    }
    if (paperDialog) {
        AlertDialog(
            onDismissRequest = { paperDialog = false },
            title = { Text("Paper size") },
            text = { ChipRow(PAPER_NAMES, vm.paper) { if (!vm.busy) vm.changePaper(it) } },
            confirmButton = { TextButton({ paperDialog = false }) { Text("Done") } }
        )
    }
}

@Composable
private fun FilterTile(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    val c = MaterialTheme.colorScheme
    Column(Modifier.clickable(onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = if (selected) c.primaryContainer else c.surfaceVariant,
            border = if (selected) BorderStroke(2.dp, c.primary) else null,
            modifier = Modifier.size(58.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, label, tint = if (selected) c.primary else c.onSurfaceVariant, modifier = Modifier.size(26.dp))
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 11.sp, color = if (selected) c.primary else c.onSurfaceVariant, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal)
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val tint = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    Column(Modifier.clickable(enabled = enabled, onClick = onClick).padding(horizontal = 6.dp, vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(24.dp))
        Text(label, fontSize = 11.sp, color = tint)
    }
}

// ---------------------------------------------------------------- documents

@Composable
fun DocumentsScreen(vm: AppViewModel, onView: (DocEntry) -> Unit, onShare: (DocEntry) -> Unit) {
    LaunchedEffect(Unit) { vm.refreshRecents() }
    var query by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<DocEntry?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<DocEntry?>(null) }
    val shown = vm.recents.filter { it.name.contains(query.trim(), ignoreCase = true) }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Text("Documents", fontSize = 24.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 16.dp, bottom = 10.dp))
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = RoundedCornerShape(28.dp),
            placeholder = { Text("Search documents") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) }
        )
        Spacer(Modifier.height(12.dp))
        if (shown.isEmpty()) EmptyState(if (vm.recents.isEmpty()) "No documents yet.\nScanned PDFs appear here." else "No document matches your search.")
        LazyVerticalGrid(
            GridCells.Fixed(2), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            gridItems(shown) { e ->
                val exists = File(e.pdf).exists()
                var menu by remember { mutableStateOf(false) }
                Surface(
                    onClick = { if (exists) onView(e) }, shape = RoundedCornerShape(16.dp), shadowElevation = 2.dp,
                    color = MaterialTheme.colorScheme.surface
                ) {
                    Column {
                        DocThumb(e, Modifier.fillMaxWidth().aspectRatio(0.78f))
                        Row(Modifier.padding(start = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(e.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Muted("${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(e.created))} - ${e.pages} p", 11)
                            }
                            Box {
                                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                                DropdownMenu(menu, { menu = false }) {
                                    DropdownMenuItem({ Text("Print") }, { menu = false; vm.openForPrint(e) }, enabled = exists, leadingIcon = { Icon(Icons.Rounded.Print, null) })
                                    DropdownMenuItem({ Text("Share") }, { menu = false; onShare(e) }, enabled = exists, leadingIcon = { Icon(Icons.Rounded.Share, null) })
                                    DropdownMenuItem({ Text("Rename") }, { menu = false; renameText = e.name; renameTarget = e }, enabled = exists, leadingIcon = { Icon(Icons.Rounded.Edit, null) })
                                    DropdownMenuItem({ Text("Delete") }, { menu = false; deleteTarget = e }, leadingIcon = { Icon(Icons.Rounded.Delete, null) })
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    renameTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename PDF") },
            text = { OutlinedTextField(renameText, { renameText = it }, singleLine = true, label = { Text("File name") }) },
            confirmButton = { TextButton({ vm.renameRecent(t, renameText); renameTarget = null }) { Text("Save") } },
            dismissButton = { TextButton({ renameTarget = null }) { Text("Cancel") } }
        )
    }
    deleteTarget?.let { t ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete document?") },
            text = { Text("\"${t.name}\" will be removed from this phone.") },
            confirmButton = { TextButton({ vm.deleteRecent(t); deleteTarget = null }) { Text("Delete") } },
            dismissButton = { TextButton({ deleteTarget = null }) { Text("Cancel") } }
        )
    }
}

// ---------------------------------------------------------------- settings

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface, shadowElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel) {
    val prefs = vm.prefs
    var paper by remember { mutableIntStateOf(prefs.paper) }
    var margin by remember { mutableIntStateOf(prefs.marginMm) }
    var quality by remember { mutableIntStateOf(prefs.quality) }
    var crop by remember { mutableStateOf(prefs.autoCrop) }
    var cw by remember { mutableStateOf(prefs.customW.toString()) }
    var ch by remember { mutableStateOf(prefs.customH.toString()) }
    var confirm by remember { mutableStateOf(false) }
    val margins = listOf(0, 5, 10, 15)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Settings", fontSize = 24.sp, fontWeight = FontWeight.Bold)
        SettingsCard("PDF") {
            Text("Default paper size")
            ChipRow(PAPER_NAMES, paper) { paper = it; prefs.paper = it; vm.paper = it }
            if (paper == 4) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cw, { cw = it.filter(Char::isDigit).take(4); cw.toIntOrNull()?.let { v -> prefs.customW = v } },
                        Modifier.width(140.dp), label = { Text("Width mm") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    OutlinedTextField(ch, { ch = it.filter(Char::isDigit).take(4); ch.toIntOrNull()?.let { v -> prefs.customH = v } },
                        Modifier.width(140.dp), label = { Text("Height mm") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
            }
            Text("Page margin")
            ChipRow(margins.map { "$it mm" }, margins.indexOf(margin).coerceAtLeast(0)) { margin = margins[it]; prefs.marginMm = margin }
            Text("Quality (colour pages)")
            ChipRow(listOf("Small file", "Balanced", "High"), quality) { quality = it; prefs.quality = it }
        }
        SettingsCard("Scanning") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Detect and crop the page automatically", Modifier.weight(1f))
                Switch(crop, { crop = it; prefs.autoCrop = it })
            }
        }
        SettingsCard("Privacy and storage") {
            Muted(
                "All scanning happens on this device. The app has no internet permission, no ads and no account; the camera permission is used only for the scanner. " +
                    "Your original files are kept unchanged; processed PDFs are stored separately in the app's private storage."
            )
            OutlinedButton({ confirm = true }) {
                Icon(Icons.Rounded.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Delete history and stored files")
            }
        }
        Muted("Smart Scan 1.2.0", 12)
    }

    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete everything?") },
            text = { Text("This removes the document history, generated PDFs and stored copies of scanned images from this app. Files you saved elsewhere are not affected.") },
            confirmButton = { TextButton({ vm.clearAllData(); confirm = false }) { Text("Delete") } },
            dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } }
        )
    }
}
