package app.pdfdoc.data.pdf

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import java.io.File
import java.io.IOException

/**
 * Opens [file] for text extraction, or null when it cannot be read (for example it was removed
 * while the screen was open). Text features then quietly find nothing instead of crashing.
 */
fun openTextDocument(file: File): PDDocument? {
    if (!file.exists()) return null
    return try {
        PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly())
    } catch (e: IOException) {
        null
    }
}

/**
 * Calls [onLow] when the system asks the app to free memory, so screens can drop cached page
 * images before the device runs out. Call [unregister] from onCleared.
 */
class MemoryTrim(private val context: Context, private val onLow: () -> Unit) : ComponentCallbacks2 {
    init {
        context.registerComponentCallbacks(this)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) onLow()
    }

    override fun onLowMemory() = onLow()

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    fun unregister() = context.unregisterComponentCallbacks(this)
}
