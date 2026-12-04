package com.jayra.app.util

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import com.jayra.app.JayraApp
import com.jayra.app.MainActivity
import timber.log.Timber
import kotlin.system.exitProcess

class ErrorHandler @JvmOverloads constructor(
    private val appContext: Context? = JayraApp.appContextOrNull(),
    private val previousHandler: Thread.UncaughtExceptionHandler? = null
) : Thread.UncaughtExceptionHandler {

    override fun uncaughtException(thread: Thread, throwable: Throwable) {
        Timber.e(throwable, "Uncaught Exception")

        val context = appContext ?: JayraApp.appContextOrNull()
        if (context == null || isCrashLoopDetected(context)) {
            previousHandler?.uncaughtException(thread, throwable)
            return
        }

        val summary = buildCrashSummary(throwable)
        saveLastCrashSummary(context, summary)
        showCrashNoticeOffMainThread(context, summary)

        try {
            Thread.sleep(650L)
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }

        try {
            val restartIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                putExtra(EXTRA_LAST_CRASH_SUMMARY, summary)
            }
            context.startActivity(restartIntent)
        } catch (restartError: Exception) {
            Timber.e(restartError, "Gagal memulai ulang MainActivity")
        }

        Process.killProcess(Process.myPid())
        exitProcess(10)
    }

    private fun showCrashToastSafely(context: Context) {
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Toast.makeText(context, CRASH_TOAST_MESSAGE, Toast.LENGTH_LONG).show()
            } else {
                val mainLooper = Looper.getMainLooper()
                if (mainLooper != null) {
                    Handler(mainLooper).post {
                        runCatching {
                            Toast.makeText(context, CRASH_TOAST_MESSAGE, Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    Thread {
                        runCatching {
                            Looper.prepare()
                            Toast.makeText(context, CRASH_TOAST_MESSAGE, Toast.LENGTH_LONG).show()
                            Looper.loop()
                        }
                    }.start()
                }
            }
        } catch (_: Exception) {
            // Abaikan bila sistem UI tidak lagi menerima Toast
        }
    }

    private fun showCrashNoticeOffMainThread(context: Context, summary: String) {
        val message = "$CRASH_TOAST_MESSAGE ($summary)"
        try {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                Thread {
                    runCatching {
                        Looper.prepare()
                        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        Looper.loop()
                    }
                }.start()
            } else {
                val mainLooper = Looper.getMainLooper()
                if (mainLooper != null) {
                    Handler(mainLooper).post {
                        runCatching {
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                        }
                    }
                } else {
                    showCrashToastSafely(context)
                }
            }
        } catch (_: Exception) {
            showCrashToastSafely(context)
        }
    }

    private fun buildCrashSummary(throwable: Throwable): String {
        val frame = throwable.stackTrace.firstOrNull { it.className.startsWith("com.jayra") }
            ?: throwable.stackTrace.firstOrNull()
        val loc = frame?.let { "${it.fileName ?: it.className.substringAfterLast('.')}:${it.lineNumber}" }
            ?: "unknown"
        val msg = throwable.localizedMessage?.take(80)?.replace('\n', ' ') ?: "-"
        return "${throwable.javaClass.simpleName}: $msg [$loc]"
    }

    private fun saveLastCrashSummary(context: Context, summary: String) {
        runCatching {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_CRASH_SUMMARY, summary)
                .commit()
        }
    }

    private fun isCrashLoopDetected(context: Context): Boolean {
        return try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val lastCrashAt = prefs.getLong(KEY_LAST_CRASH_TIMESTAMP, 0L)
            prefs.edit().putLong(KEY_LAST_CRASH_TIMESTAMP, now).commit()
            (now - lastCrashAt) in 1L..CRASH_LOOP_COOLDOWN_MS
        } catch (_: Exception) {
            false
        }
    }

    companion object {
        const val CRASH_TOAST_MESSAGE =
            "Terjadi kesalahan tak terduga. Aplikasi akan dimulai ulang."
        const val EXTRA_LAST_CRASH_SUMMARY = "extra_last_crash_summary"
        private const val PREFS_NAME = "jayra_crash_guard_prefs"
        private const val KEY_LAST_CRASH_TIMESTAMP = "last_crash_timestamp"
        private const val KEY_LAST_CRASH_SUMMARY = "last_crash_summary"
        private const val CRASH_LOOP_COOLDOWN_MS = 4_000L
    }
}
