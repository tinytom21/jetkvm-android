package io.github.tinytom21.jetpad

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * A small in-memory debug log (the last few hundred lines) that can be copied from the app,
 * so problems can be reported without a computer or USB debugging. Also goes to logcat.
 */
object AppLog {
    private const val MAX_LINES = 3000
    private val lines = ArrayDeque<String>()
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.UK)

    fun i(tag: String, message: String) = add("I", tag, message).also { Log.i(tag, message) }
    fun w(tag: String, message: String, error: Throwable? = null) =
        add("W", tag, message + (error?.let { " ($it)" } ?: "")).also { Log.w(tag, message, error) }
    fun d(tag: String, message: String) = add("D", tag, message).also { Log.d(tag, message) }

    @Synchronized
    private fun add(level: String, tag: String, message: String) {
        lines.addLast("${time.format(Date())} $level $tag: $message")
        while (lines.size > MAX_LINES) lines.removeFirst()
    }

    @Synchronized
    fun text(): String = lines.joinToString("\n")

    private fun report(context: Context): String {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }
        return "Jetpad $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n" + text()
    }

    /**
     * Saves the log as a text file in the phone's Downloads folder, so it can be attached
     * anywhere later (Android 10+; older phones get the share menu instead).
     */
    fun save(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            share(context)
            return
        }
        try {
            val name = "jetpad-log-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.UK).format(Date()) + ".txt"
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("no Downloads folder")
            resolver.openOutputStream(uri)!!.use { it.write(report(context).toByteArray()) }
            Toast.makeText(context, "Saved to Downloads: $name", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            w("AppLog", "Couldn't save the log", e)
            share(context)
        }
    }

    /**
     * Opens Android's share menu with the log as a text file, so it can go to any app
     * (big logs are often refused when pasted).
     */
    fun share(context: Context) {
        try {
            val dir = File(context.cacheDir, "logs").apply { mkdirs() }
            val file = File(dir, "jetpad-debug-log.txt")
            file.writeText(report(context))
            val uri = FileProvider.getUriForFile(context, context.packageName + ".logs", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "Jetpad debug log")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(send, "Share debug log").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (e: Exception) {
            w("AppLog", "Couldn't share the log", e)
            copyToClipboard(context)
        }
    }

    /** Copies the most recent part of the log (small enough to paste anywhere). */
    fun copyToClipboard(context: Context) {
        val all = report(context)
        val text = if (all.length > CLIPBOARD_MAX) "…" + all.takeLast(CLIPBOARD_MAX) else all
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Jetpad debug log", text))
    }

    private const val CLIPBOARD_MAX = 20_000
}
