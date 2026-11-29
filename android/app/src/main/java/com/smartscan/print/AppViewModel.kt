package com.smartscan.print

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Screen { HOME, REVIEW, PRINT, RECENTS, SETTINGS, CAMERA }

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx = app.applicationContext
    val prefs = Prefs(ctx)
    private val history = History(ctx)

    var screen by mutableStateOf(Screen.HOME)
    val pages = mutableStateListOf<ScanPage>()
    var current by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var status by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    var modeChoice by mutableIntStateOf(Native.MODE_AUTO)
    var paper by mutableIntStateOf(prefs.paper)
    var pdfFile by mutableStateOf<File?>(null)
    var pdfPages by mutableIntStateOf(0)
    var pdfMonochrome by mutableStateOf(true)
    var recents by mutableStateOf<List<DocEntry>>(emptyList())

    /** Set by the "Smart Black & White" / "Toner Saver" shortcuts for the next import. */
    var forcedMode = Native.MODE_AUTO
    /** True when the in-app camera should add pages to the current document instead of starting a new one. */
    var cameraAppend = false
    /** Set by "Print Document": jump to the print screen as soon as the PDF is ready. */
    var printWhenReady = false

    private var docId = -1L
    private var docName = ""

    fun go(s: Screen) {
        if (s == Screen.RECENTS) refreshRecents()
        screen = s
    }

    fun refreshRecents() {
        viewModelScope.launch(Dispatchers.IO) { recents = history.list() }
    }

    /** Imports the files, processes them automatically and builds the PDF. append = add to the current document. */
    fun ingest(uris: List<Uri>, append: Boolean = false) {
        if (uris.isEmpty() || busy) return
        if (!append) {
            pages.forEach { it.release() }
            pages.clear()
            pdfFile = null
            pdfPages = 0
            docId = -1
            current = 0
            docName = "Scan_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            modeChoice = forcedMode
        }
        forcedMode = Native.MODE_AUTO
        screen = Screen.REVIEW
        busy = true
        status = "Reading files..."
        viewModelScope.launch(Dispatchers.Default) {
            try {
                val imported = Pipeline.importUris(ctx, uris)
                if (imported.isEmpty()) {
                    message = "Could not read the selected file."
                } else {
                    withContext(Dispatchers.Main) { pages.addAll(imported) }
                    imported.forEachIndexed { i, p ->
                        status = "Processing ${i + 1} of ${imported.size}..."
                        Pipeline.run(p, modeChoice, prefs.autoCrop)
                    }
                    if (pages.any { it.failed }) message = "Some images could not be processed and were skipped."
                    buildPdf()
                }
            } catch (e: Throwable) {
                message = "Something went wrong: ${e.message}"
            }
            busy = false
            if (printWhenReady && pdfFile != null) screen = Screen.PRINT
            printWhenReady = false
            if (pages.isEmpty()) screen = Screen.HOME
        }
    }

    private fun buildPdf() {
        val ok = pages.filter { it.handle != 0L }
        if (ok.isEmpty()) {
            status = "Nothing could be processed."
            return
        }
        status = "Creating PDF..."
        val (w, h) = prefs.paperPt()
        val bytes = Native.buildPdf(ok.map { it.handle }.toLongArray(), w, h, prefs.marginPt(), prefs.jpegQuality())
        if (bytes == null) {
            status = "PDF creation failed."
            return
        }
        val dir = File(ctx.filesDir, "docs").apply { mkdirs() }
        val f = File(dir, "$docName.pdf")
        f.writeBytes(bytes)
        pdfFile = f
        pdfPages = ok.size
        pdfMonochrome = ok.all { it.mode == Native.MODE_BW || it.mode == Native.MODE_SAVER || it.mode == Native.MODE_GRAY }
        docId = history.upsert(docId, docName, f.absolutePath, ok.size, ok.first().mode)
        status = "PDF ready: ${ok.size} page(s), ${bytes.size / 1024} KB"
    }

    private fun relaunch(work: () -> Unit) {
        if (busy) return
        busy = true
        viewModelScope.launch(Dispatchers.Default) {
            try {
                work()
                buildPdf()
            } catch (e: Throwable) {
                message = "Something went wrong: ${e.message}"
            }
            busy = false
        }
    }

    fun changeMode(m: Int) {
        modeChoice = m
        relaunch {
            pages.forEachIndexed { i, p ->
                status = "Processing ${i + 1} of ${pages.size}..."
                Pipeline.run(p, m, prefs.autoCrop)
            }
        }
    }

    fun rotateCurrent() {
        val p = pages.getOrNull(current) ?: return
        p.rotate = (p.rotate + 90) % 360
        relaunch {
            status = "Rotating..."
            Pipeline.run(p, modeChoice, prefs.autoCrop)
        }
    }

    fun removeCurrent() {
        val p = pages.getOrNull(current) ?: return
        p.release()
        pages.remove(p)
        if (pages.isEmpty()) {
            pdfFile = null
            screen = Screen.HOME
            return
        }
        current = current.coerceAtMost(pages.size - 1)
        relaunch { }
    }

    fun changePaper(index: Int) {
        prefs.paper = index
        paper = index
        if (pages.isNotEmpty()) relaunch { }
    }

    /** Opens a stored PDF from "Recent documents" on the print screen. */
    fun openForPrint(e: DocEntry) {
        pages.forEach { it.release() }
        pages.clear()
        pdfFile = File(e.pdf)
        pdfPages = e.pages
        pdfMonochrome = e.mode == Native.MODE_BW || e.mode == Native.MODE_SAVER || e.mode == Native.MODE_GRAY
        docName = e.name
        screen = Screen.PRINT
    }

    fun deleteRecent(e: DocEntry) {
        history.delete(e)
        refreshRecents()
    }

    fun clearAllData() {
        pages.forEach { it.release() }
        pages.clear()
        pdfFile = null
        history.clearEverything()
        recents = emptyList()
        message = "History and all stored files were deleted."
    }

    private fun cleanName(n: String): String =
        n.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_").removeSuffix(".pdf").trim().take(80)

    /** Renames the current document and its PDF file. */
    fun rename(newName: String) {
        val clean = cleanName(newName)
        if (clean.isBlank()) { message = "Enter a name."; return }
        val old = pdfFile
        if (old == null) { docName = clean; return }
        val nf = File(old.parentFile, "$clean.pdf")
        if (nf != old && nf.exists()) { message = "A document with that name already exists."; return }
        if (nf == old || old.renameTo(nf)) {
            docName = clean
            pdfFile = nf
            val mode = pages.firstOrNull { it.handle != 0L }?.mode ?: Native.MODE_BW
            docId = history.upsert(docId, clean, nf.absolutePath, pdfPages, mode)
            message = "Renamed to $clean.pdf"
        } else message = "Could not rename the file."
    }

    /** Renames a document from the Recent documents list. */
    fun renameRecent(e: DocEntry, newName: String) {
        val clean = cleanName(newName)
        if (clean.isBlank()) { message = "Enter a name."; return }
        val old = File(e.pdf)
        val nf = File(old.parentFile, "$clean.pdf")
        if (nf != old && nf.exists()) { message = "A document with that name already exists."; return }
        if (nf == old || !old.exists() || old.renameTo(nf)) {
            history.rename(e.id, clean, nf.absolutePath)
            if (pdfFile == old) { pdfFile = nf; docName = clean }
            refreshRecents()
        } else message = "Could not rename the file."
    }

    /** Moves the current page one place left (-1) or right (+1) and rebuilds the PDF. */
    fun movePage(delta: Int) {
        val to = current + delta
        if (busy || current !in pages.indices || to !in pages.indices) return
        val p = pages.removeAt(current)
        pages.add(to, p)
        current = to
        relaunch { }
    }

    /** Writes every processed page as a JPEG (for sharing as pictures) and returns the files. */
    fun exportImages(onReady: (List<File>) -> Unit) {
        val src = pages.filter { it.handle != 0L }
        if (src.isEmpty()) { message = "Nothing to share yet."; return }
        viewModelScope.launch(Dispatchers.IO) {
            val dir = File(ctx.cacheDir, "camera").apply { mkdirs() }
            val files = src.mapIndexedNotNull { i, p ->
                Native.encode(p.handle, 1, 92, 0)?.let { b ->
                    File(dir, "${documentName()}_${i + 1}.jpg").also { it.writeBytes(b) }
                }
            }
            withContext(Dispatchers.Main) { if (files.isEmpty()) message = "Could not create the images." else onReady(files) }
        }
    }

    fun documentName(): String = docName.ifBlank { "Scan" }

    override fun onCleared() {
        pages.forEach { it.release() }
        super.onCleared()
    }
}
