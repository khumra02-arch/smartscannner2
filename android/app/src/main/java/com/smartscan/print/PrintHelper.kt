package com.smartscan.print

import android.app.Activity
import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Printing goes through Android's print framework, so every installed print service works
 * (Mopria/IPP over Wi-Fi, vendor plugins, Bluetooth and USB OTG printers where the device and
 * printer support them). Copies and the printer itself are chosen in the system print dialog.
 */
object PrintHelper {
    private fun media(paper: Int, cw: Int, ch: Int, landscape: Boolean): PrintAttributes.MediaSize {
        val base = when (paper) {
            0 -> PrintAttributes.MediaSize.ISO_A4
            1 -> PrintAttributes.MediaSize.ISO_A3
            2 -> PrintAttributes.MediaSize.ISO_A5
            3 -> PrintAttributes.MediaSize.NA_LETTER
            else -> PrintAttributes.MediaSize("custom", "Custom", (cw * 1000 / 25.4).toInt(), (ch * 1000 / 25.4).toInt())
        }
        return if (landscape) base.asLandscape() else base.asPortrait()
    }

    /** duplex: 0 single-sided, 1 long edge, 2 short edge. */
    fun print(
        activity: Activity, file: File, jobName: String, pages: Int, paper: Int, customW: Int, customH: Int,
        landscape: Boolean, duplex: Int, monochrome: Boolean
    ) {
        val pm = activity.getSystemService(Context.PRINT_SERVICE) as PrintManager
        val attrs = PrintAttributes.Builder()
            .setMediaSize(media(paper, customW, customH, landscape))
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .setColorMode(if (monochrome) PrintAttributes.COLOR_MODE_MONOCHROME else PrintAttributes.COLOR_MODE_COLOR)
            .setDuplexMode(
                when (duplex) {
                    1 -> PrintAttributes.DUPLEX_MODE_LONG_EDGE
                    2 -> PrintAttributes.DUPLEX_MODE_SHORT_EDGE
                    else -> PrintAttributes.DUPLEX_MODE_NONE
                }
            )
            .build()
        pm.print(jobName, PdfAdapter(file, jobName, pages), attrs)
    }

    private class PdfAdapter(private val file: File, private val name: String, private val pages: Int) :
        PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?, newAttributes: PrintAttributes?, cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback, extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$name.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(pages)
                .build()
            callback.onLayoutFinished(info, newAttributes != oldAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>?, destination: ParcelFileDescriptor, cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            try {
                FileInputStream(file).use { input ->
                    FileOutputStream(destination.fileDescriptor).use { out -> input.copyTo(out) }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            }
        }
    }
}
