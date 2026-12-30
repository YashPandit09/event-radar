package com.yashpandit.eventradar.diagnostics

import android.content.Context
import android.content.Intent
import android.os.Build
import com.yashpandit.eventradar.BuildConfig
import com.yashpandit.eventradar.R
import com.yashpandit.eventradar.data.AtomicJsonStore
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.time.Instant

/** P2 #16: Captures uncaught exceptions to a local file with zero analytics SDKs. */
object CrashLogger {
    private const val FILE_NAME = "crash_log.txt"
    private const val MAX_BYTES = 64_000

    private fun logFile(context: Context): File = File(context.applicationContext.filesDir, FILE_NAME)

    fun install(context: Context) {
        val appCtx = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val entry = buildString {
                    appendLine("=== Crash ${Instant.now()} | v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | SDK ${Build.VERSION.SDK_INT} | ${Build.MANUFACTURER} ${Build.MODEL} ===")
                    appendLine("Thread: ${thread.name}")
                    appendLine(sw.toString())
                }
                val file = logFile(appCtx)
                val existing = AtomicJsonStore.readText(file).orEmpty()
                val combined = (entry + "\n" + existing).take(MAX_BYTES)
                AtomicJsonStore.writeText(file, combined)
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    fun readLog(context: Context): String = AtomicJsonStore.readText(logFile(context)).orEmpty()

    fun clearLog(context: Context) = AtomicJsonStore.delete(logFile(context))

    fun shareLog(context: Context) {
        val text = readLog(context).ifBlank { "No crashes recorded on this device." }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "${context.getString(R.string.app_name)} Crash Log (v${BuildConfig.VERSION_NAME})")
            putExtra(Intent.EXTRA_TEXT, text.take(12_000))
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Share Crash Log")) }
    }
}
