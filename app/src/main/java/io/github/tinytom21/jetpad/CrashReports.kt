package io.github.tinytom21.jetpad

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Remembers why the app last crashed, so the next launch can show it (with a copy button)
 * instead of walking straight back into the same crash.
 *
 * Java/Kotlin crashes are written to a file by an uncaught-exception handler. Native
 * crashes (inside WebRTC) can't be caught, so Android's own record of how the app last
 * exited is checked as well.
 */
object CrashReports {
    private const val FILE = "last-crash.txt"
    private const val PREFS = "crash"
    private const val SEEN_EXIT = "seenExitTimestamp"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
                File(app.filesDir, FILE).writeText(header(app) + "Thread: ${thread.name}\n\n" + trace)
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** The report from the last crash, if there's one that hasn't been dismissed. */
    fun pending(context: Context): String? {
        val file = File(context.filesDir, FILE)
        if (file.exists()) return file.readText()
        return lastNativeCrash(context)
    }

    fun dismiss(context: Context) {
        File(context.filesDir, FILE).delete()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        latestExit(context)?.let {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(SEEN_EXIT, it.timestamp).apply()
        }
    }

    private fun lastNativeCrash(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val exit = latestExit(context) ?: return null
        val seen = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong(SEEN_EXIT, 0)
        if (exit.timestamp <= seen) return null
        if (exit.reason != ApplicationExitInfo.REASON_CRASH_NATIVE &&
            exit.reason != ApplicationExitInfo.REASON_CRASH
        ) return null
        val kind = if (exit.reason == ApplicationExitInfo.REASON_CRASH_NATIVE) "Native crash" else "Crash"
        return header(context) +
            "$kind at ${formatTime(exit.timestamp)}\n" +
            "Description: ${exit.description ?: "none"}\n" +
            "(Android keeps few details for native crashes; this may be all there is.)"
    }

    private fun latestExit(context: Context): ApplicationExitInfo? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        return am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull()
    }

    private fun header(context: Context): String {
        val version = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            "?"
        }
        return "Jetpad $version on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})\n" +
            "Reported ${formatTime(System.currentTimeMillis())}\n"
    }

    private fun formatTime(millis: Long) =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.UK).format(Date(millis))
}
