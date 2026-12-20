package app.pdfdoc.ui.common

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.FileOutputStream

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Returns false when the system refuses to pass [uri] on (a link another app gave us without
 * the right to share it further); the caller can then retry with a copy of our own.
 */
fun sharePdf(context: Context, uri: Uri, title: String): Boolean {
    val send = Intent(Intent.ACTION_SEND)
        .setType("application/pdf")
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return startSafely(context, Intent.createChooser(send, title))
}

/** Sends any file (for example the original Word file of a converted document). */
fun shareFile(context: Context, uri: Uri, mime: String, title: String) {
    val send = Intent(Intent.ACTION_SEND)
        .setType(mime)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, title))
}

/** Like [sharePdf]: false when the system refuses to pass [uri] on. */
fun openPdfWith(context: Context, uri: Uri, title: String): Boolean {
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, "application/pdf")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    return startSafely(context, Intent.createChooser(view, title))
}

private fun startSafely(context: Context, intent: Intent): Boolean = try {
    context.startActivity(intent)
    true
} catch (e: SecurityException) {
    false
} catch (e: android.content.ActivityNotFoundException) {
    true
}

/** Hands the original PDF bytes to the system print framework. */
fun printPdf(context: Context, uri: Uri, name: String) {
    // The print framework rejects an empty job name (the title is empty while a document loads).
    val jobName = name.ifBlank { "PDFdoc" }
    val printManager = context.getSystemService(PrintManager::class.java) ?: return
    val adapter = object : PrintDocumentAdapter() {
        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes,
            cancellationSignal: CancellationSignal,
            callback: LayoutResultCallback,
            extras: Bundle?,
        ) {
            if (cancellationSignal.isCanceled) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder(jobName)
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .build()
            callback.onLayoutFinished(info, oldAttributes != newAttributes)
        }

        override fun onWrite(
            pages: Array<out PageRange>,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal,
            callback: WriteResultCallback,
        ) {
            try {
                context.contentResolver.openInputStream(uri)!!.use { input ->
                    FileOutputStream(destination.fileDescriptor).use { input.copyTo(it) }
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message)
            }
        }
    }
    runCatching { printManager.print(jobName, adapter, null) }
}

/**
 * Dictation through the system speech recognizer, preferring on-device recognition.
 * Returns null when the device has no recognizer; otherwise a function that starts listening.
 */
@androidx.compose.runtime.Composable
fun rememberDictation(onText: (String) -> Unit): (() -> Unit)? {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            ?.takeIf { it.isNotBlank() }?.let(onText)
    }
    val intent = androidx.compose.runtime.remember {
        android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
    }
    val available = androidx.compose.runtime.remember { intent.resolveActivity(context.packageManager) != null }
    return if (available) ({ runCatching { launcher.launch(intent) } }) else null
}
