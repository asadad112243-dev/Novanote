package com.novanote.app

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Saves the last crash to a file so it can be shown on the next launch.
 * Useful when there is no adb/logcat, e.g. when building on the phone itself.
 */
object CrashReporter {
    private fun file(context: Context) = File(context.filesDir, "last_crash.txt")

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            record(app, error, thread.name)
            previous?.uncaughtException(thread, error)
        }
    }

    fun record(context: Context, error: Throwable, thread: String = "") {
        runCatching {
            val header = "Nova Note crash report\n" +
                "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}\n" +
                "Thread: $thread\n\n"
            file(context).writeText(header + Log.getStackTraceString(error))
        }
    }

    fun pending(context: Context): String? =
        file(context).takeIf { it.exists() }?.readText()

    fun clear(context: Context) {
        file(context).delete()
    }
}
