package com.workofaditya.scinet

import android.content.Context
import android.util.Log
import java.io.Closeable
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet

/**
 * App-private diagnostics shared by Android logcat and the in-app Logs sheet.
 * Entries stay in memory and are discarded when a new app session starts.
 */
internal object NetworkLogStore {
    const val TAG = "SciNET-Network"

    private const val DIRECTORY = "scinet-diagnostics"
    private const val FILE_NAME = "network.log"
    private const val MAX_BUFFER_CHARS = 1_500_000
    private const val TRIM_TO_CHARS = 1_000_000
    private const val MAX_VISIBLE_CHARS = 64 * 1024

    private val lock = Any()
    private val buffer = StringBuilder()
    private val listeners = CopyOnWriteArraySet<(String) -> Unit>()
    @Volatile private var appContext: Context? = null

    internal class Subscription(
        val initialText: String,
        private val unsubscribe: () -> Unit
    ) : Closeable {
        override fun close() = unsubscribe()
    }

    fun startSession(context: Context) {
        val app = context.applicationContext
        synchronized(lock) {
            appContext = app
            buffer.setLength(0)
            listeners.forEach { listener -> runCatching { listener("") } }
        }

        // Remove a log left behind by older builds. New entries are never written to disk.
        runCatching {
            File(File(app.filesDir, DIRECTORY), FILE_NAME).delete()
        }
        i("Diagnostics session started; logs are kept in memory for this app launch.")
    }

    fun initialize(context: Context) {
        val app = context.applicationContext
        val isFirstInitialization = synchronized(lock) {
            val first = appContext == null
            appContext = app
            first
        }
        if (isFirstInitialization) {
            i("Diagnostics initialized; log storage is memory-only.")
        }
    }

    fun d(message: String) = append("D", message, null)
    fun i(message: String) = append("I", message, null)
    fun w(message: String, error: Throwable? = null) = append("W", message, error)
    fun e(message: String, error: Throwable? = null) = append("E", message, error)

    fun read(context: Context): String = synchronized(lock) {
        buffer.toString()
    }

    /**
     * Returns the current in-memory snapshot and forwards only entries added
     * after the subscription starts.
     */
    fun observe(context: Context, listener: (String) -> Unit): Subscription =
        synchronized(lock) {
            val initialText = buffer.toString().takeLast(MAX_VISIBLE_CHARS)
            listeners.add(listener)
            Subscription(initialText) { listeners.remove(listener) }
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

        synchronized(lock) {
            buffer.append(entry)
            if (buffer.length > MAX_BUFFER_CHARS) {
                buffer.delete(0, buffer.length - TRIM_TO_CHARS)
                val firstNewline = buffer.indexOf("\n")
                if (firstNewline >= 0) buffer.delete(0, firstNewline + 1)
            }
            listeners.forEach { listener ->
                runCatching { listener(entry) }
            }
        }
    }
}
