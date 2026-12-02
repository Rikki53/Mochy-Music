// FileLogTree.kt

package com.riki.chordwave.utils

import android.content.Context
import android.util.Log
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * A Timber tree that mirrors log lines into a file, so a debug build can hand
 * its log to someone without a computer attached. Only planted in debug builds.
 * The file is capped: once it grows past MaxBytes, only the newest KeepBytes
 * are kept, so it never fills the phone up.
 */
class FileLogTree(context: Context) : Timber.Tree() {
    private val file = logFile(context)
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    override fun log(priority: Int, tag: String?, message: String, t: Throwable?) {
        synchronized(this) {
            val level = when (priority) {
                Log.VERBOSE -> "V"
                Log.DEBUG -> "D"
                Log.INFO -> "I"
                Log.WARN -> "W"
                Log.ERROR -> "E"
                else -> "?"
            }
            val line = buildString {
                append(dateFormat.format(Date()))
                append(' ').append(level).append('/')
                append(tag ?: "?").append(": ").append(message)
                if (t != null) append('\n').append(Log.getStackTraceString(t))
                append('\n')
            }
            runCatching {
                if (file.length() > MaxBytes) trim()
                file.parentFile?.mkdirs()
                file.appendText(line)
            }
        }
    }

    // keep only the newest part, so the log that leads up to a bug survives
    private fun trim() {
        runCatching {
            val bytes = file.readBytes()
            if (bytes.size <= KeepBytes) return
            file.writeBytes(bytes.copyOfRange(bytes.size - KeepBytes, bytes.size))
        }
    }

    companion object {
        private const val MaxBytes = 512L * 1024
        private const val KeepBytes = 256 * 1024
        const val LogDir = "logs"
        const val LogName = "chordwave.log"

        /** the file the tree writes to, so the export button can share it */
        fun logFile(context: Context): File = File(File(context.cacheDir, LogDir), LogName)
    }
}
