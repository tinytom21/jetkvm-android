package io.github.tinytom21.jetpad

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale

/**
 * A small in-memory debug log (the last few hundred lines) that can be copied from the app,
 * so problems can be reported without a computer or USB debugging. Also goes to logcat.
 */
object AppLog {
    private const val MAX_LINES = 400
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

    fun copyToClipboard(context: Context) {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }
        val report = "Jetpad $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}\n\n" + text()
        context.getSystemService(ClipboardManager::class.java)
            .setPrimaryClip(ClipData.newPlainText("Jetpad debug log", report))
    }
}
