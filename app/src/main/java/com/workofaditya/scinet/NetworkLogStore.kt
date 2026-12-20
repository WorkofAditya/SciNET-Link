package com.workofaditya.scinet

import android.content.Context
import android.util.Log
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * App-private diagnostics shared by Android logcat and the in-app Logs sheet.
 * The log is bounded, survives process restarts, and never requires READ_LOGS.
 */
internal object NetworkLogStore {
    const val TAG = "SciNET-Network"

    private const val DIRECTORY = "scinet-diagnostics"
    private const val FILE_NAME = "network.log"
    private const val MAX_FILE_BYTES = 1_500_000L
    private const val TRIM_TO_BYTES = 1_000_000

    private val lock = Any()
    @Volatile private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        i("Diagnostics initialized; app-private log storage is ready.")
    }

    fun d(message: String) = append("D", message, null)
    fun i(message: String) = append("I", message, null)
    fun w(message: String, error: Throwable? = null) = append("W", message, error)
    fun e(message: String, error: Throwable? = null) = append("E", message, error)

    fun read(context: Context): String = synchronized(lock) {
        runCatching { logFile(context.applicationContext).takeIf { it.isFile }?.readText().orEmpty() }
            .getOrElse { "Could not read SciNET diagnostics: ${it.message}" }
    }

    private fun append(level: String, message: String, error: Throwable?) {
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
        val stack = error?.let { Log.getStackTraceString(it) }.orEmpty()
        val entry = buildString {
            append(timestamp)
            append(" ")
            append(level)
            append("/")
            append(TAG)
            append(": ")
            append(message)
            append('\n')
            if (stack.isNotBlank()) {
                append(stack)
                append('\n')
            }
        }

        when (level) {
            "D" -> Log.d(TAG, message)
            "I" -> Log.i(TAG, message)
            "W" -> if (error == null) Log.w(TAG, message) else Log.w(TAG, message, error)
            else -> if (error == null) Log.e(TAG, message) else Log.e(TAG, message, error)
        }

        val context = appContext ?: return
        synchronized(lock) {
            runCatching {
                val file = logFile(context)
                file.parentFile?.mkdirs()
                file.appendText(entry)
                if (file.length() > MAX_FILE_BYTES) {
                    val tail = file.readBytes().takeLast(TRIM_TO_BYTES).toByteArray()
                    file.writeBytes(tail)
                }
            }.onFailure {
                Log.e(TAG, "Could not persist diagnostics: ${it.message}", it)
            }
        }
    }

    private fun logFile(context: Context): File =
        File(File(context.filesDir, DIRECTORY), FILE_NAME)
}
