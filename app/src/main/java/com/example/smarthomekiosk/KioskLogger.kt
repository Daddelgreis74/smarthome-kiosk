package com.example.smarthomekiosk

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object KioskLogger {
    private const val LOG_FILE_NAME = "kiosk_logs.txt"
    private const val PREV_LOG_FILE_NAME = "kiosk_logs.prev.txt"
    private const val CRASH_FILE_NAME = "latest_crash.txt"
    private const val PREFS_NAME = "kiosk_logger_prefs"
    private const val KEY_LAST_EXIT_TS = "last_logged_exit_ts"
    private const val MAX_LOG_SIZE_BYTES = 256L * 1024L // 256 KB

    private val lock = Any()
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun i(tag: String, msg: String) {
        Log.i(tag, msg)
        appendLine("I", tag, msg, null)
    }

    fun w(tag: String, msg: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.w(tag, msg, throwable)
        } else {
            Log.w(tag, msg)
        }
        appendLine("W", tag, msg, throwable)
    }

    fun e(tag: String, msg: String, throwable: Throwable? = null) {
        if (throwable != null) {
            Log.e(tag, msg, throwable)
        } else {
            Log.e(tag, msg)
        }
        appendLine("E", tag, msg, throwable)
    }

    private fun appendLine(level: String, tag: String, msg: String, throwable: Throwable?) {
        val ctx = appContext ?: return
        val timestamp = synchronized(dateFormat) { dateFormat.format(Date()) }
        val sb = StringBuilder()
        sb.append(timestamp).append(" [").append(level).append("/").append(tag).append("] ").append(msg).append('\n')
        if (throwable != null) {
            val sw = StringWriter()
            throwable.printStackTrace(PrintWriter(sw))
            sb.append(sw.toString())
            if (!sb.endsWith("\n")) sb.append('\n')
        }

        synchronized(lock) {
            try {
                val logFile = File(ctx.filesDir, LOG_FILE_NAME)
                if (logFile.exists() && logFile.length() >= MAX_LOG_SIZE_BYTES) {
                    val prevFile = File(ctx.filesDir, PREV_LOG_FILE_NAME)
                    if (prevFile.exists()) prevFile.delete()
                    logFile.renameTo(prevFile)
                }
                logFile.appendText(sb.toString())
            } catch (ex: Exception) {
                Log.e("KioskLogger", "Failed to write log file", ex)
            }
        }
    }

    fun saveCrashReport(report: String) {
        val ctx = appContext
        if (ctx != null) {
            synchronized(lock) {
                try {
                    File(ctx.filesDir, CRASH_FILE_NAME).writeText(report)
                } catch (ex: Exception) {
                    Log.e("KioskLogger", "Failed to write crash file", ex)
                }
            }
        }
        e("CRASH", report)
    }

    fun getLatestCrash(context: Context? = appContext): String {
        val ctx = context ?: appContext ?: return "Kein Kontext verfügbar."
        synchronized(lock) {
            val file = File(ctx.filesDir, CRASH_FILE_NAME)
            return if (file.exists()) {
                try {
                    file.readText().ifBlank { "Kein Absturzbericht vorhanden." }
                } catch (ex: Exception) {
                    "Fehler beim Lesen des Absturzberichts: ${ex.message}"
                }
            } else {
                "Kein Absturzbericht vorhanden."
            }
        }
    }

    fun getAppLogs(context: Context? = appContext, maxLines: Int = 400): String {
        val ctx = context ?: appContext ?: return "Kein Kontext verfügbar."
        synchronized(lock) {
            return try {
                val prevFile = File(ctx.filesDir, PREV_LOG_FILE_NAME)
                val currFile = File(ctx.filesDir, LOG_FILE_NAME)
                val lines = mutableListOf<String>()
                if (prevFile.exists()) {
                    lines.addAll(prevFile.readLines())
                }
                if (currFile.exists()) {
                    lines.addAll(currFile.readLines())
                }
                if (lines.isEmpty()) {
                    "Noch keine App-Logs vorhanden."
                } else {
                    val start = (lines.size - maxLines).coerceAtLeast(0)
                    lines.subList(start, lines.size).joinToString("\n")
                }
            } catch (ex: Exception) {
                "Fehler beim Lesen der App-Logs: ${ex.message}"
            }
        }
    }

    fun getSystemExitReasons(context: Context? = appContext, maxResults: Int = 10): String {
        val ctx = context ?: appContext ?: return "Kein Kontext verfügbar."
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            return "System Exit Reasons erst ab Android 11 (API 30) verfügbar."
        }
        return try {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val reasons = am.getHistoricalProcessExitReasons(ctx.packageName, 0, maxResults)
            if (reasons.isEmpty()) {
                "Keine historischen System-Exit-Einträge gefunden."
            } else {
                reasons.joinToString("\n\n") { info -> formatExitInfo(info) }
            }
        } catch (ex: Exception) {
            "Fehler beim Abrufen der System-Exit-Gründe: ${ex.message}"
        }
    }

    fun logNewSystemExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
            if (reasons.isEmpty()) return

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val lastTs = prefs.getLong(KEY_LAST_EXIT_TS, 0L)
            var newestTs = lastTs

            val newReasons = reasons.filter { it.timestamp > lastTs }.sortedBy { it.timestamp }
            for (info in newReasons) {
                if (info.timestamp > newestTs) newestTs = info.timestamp
                val formatted = formatExitInfo(info)
                val isSevere = info.reason == ApplicationExitInfo.REASON_CRASH ||
                    info.reason == ApplicationExitInfo.REASON_CRASH_NATIVE ||
                    info.reason == ApplicationExitInfo.REASON_ANR ||
                    info.reason == ApplicationExitInfo.REASON_LOW_MEMORY ||
                    info.reason == ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE ||
                    info.reason == ApplicationExitInfo.REASON_INITIALIZATION_FAILURE ||
                    info.reason == ApplicationExitInfo.REASON_SIGNALED
                if (isSevere) {
                    e("SystemExit", formatted.replace('\n', ' '))
                } else {
                    i("SystemExit", formatted.replace('\n', ' '))
                }
            }

            if (newestTs > lastTs) {
                prefs.edit().putLong(KEY_LAST_EXIT_TS, newestTs).apply()
            }
        } catch (ex: Exception) {
            w("KioskLogger", "Failed to inspect system exit reasons", ex)
        }
    }

    private fun formatExitInfo(info: ApplicationExitInfo): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return ""
        val ts = synchronized(dateFormat) { dateFormat.format(Date(info.timestamp)) }
        val reasonStr = when (info.reason) {
            ApplicationExitInfo.REASON_ANR -> "ANR (App reagiert nicht)"
            ApplicationExitInfo.REASON_CRASH -> "CRASH (Java/Kotlin)"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE (Native/WebView/C++)"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
            ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE"
            ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY (OOM / LMK)"
            ApplicationExitInfo.REASON_OTHER -> "OTHER"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
            ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED (OS Signal)"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
            ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
            14 -> "FREEZER"
            15 -> "PACKAGE_STATE_CHANGE"
            16 -> "PACKAGE_UPDATED (App/WebView Update)"
            else -> "UNKNOWN(${info.reason})"
        }
        val pssMb = info.pss / 1024L
        val rssMb = info.rss / 1024L
        val desc = info.description?.takeIf { it.isNotBlank() } ?: "-"
        return "[$ts] $reasonStr | status=${info.status} | importance=${info.importance} | PSS=${pssMb}MB RSS=${rssMb}MB | desc=$desc"
    }

    fun buildFullDiagnosticReport(context: Context? = appContext): String {
        val ctx = context ?: appContext ?: return "Kein Kontext verfügbar."
        val versionName = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.PackageInfoFlags.of(0)).versionName ?: "?"
            } else {
                @Suppress("DEPRECATION")
                ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: "?"
            }
        } catch (_: Exception) { "?" }

        val mi = ActivityManager.MemoryInfo()
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.getMemoryInfo(mi)
        val freeMb = mi.availMem / (1024L * 1024L)
        val totalMb = mi.totalMem / (1024L * 1024L)

        val generatedAt = synchronized(dateFormat) { dateFormat.format(Date()) }
        return buildString {
            appendLine("=== SMARTHOME KIOSK DIAGNOSE-BERICHT ===")
            appendLine("Erstellt: $generatedAt")
            appendLine("App-Version: $versionName")
            appendLine("Gerät: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("RAM: ${freeMb} MB frei / ${totalMb} MB gesamt (lowMemory=${mi.lowMemory})")
            appendLine()
            appendLine("--- SYSTEM EXIT REASONS (OS-Prozessende) ---")
            appendLine(getSystemExitReasons(ctx))
            appendLine()
            appendLine("--- LETZTER APP-ABSTURZ (Uncaught Exception) ---")
            appendLine(getLatestCrash(ctx))
            appendLine()
            appendLine("--- APP LOGS (letzte 400 Zeilen) ---")
            appendLine(getAppLogs(ctx, 400))
        }
    }

    fun clearLogs(context: Context? = appContext) {
        val ctx = context ?: appContext ?: return
        synchronized(lock) {
            try {
                File(ctx.filesDir, LOG_FILE_NAME).delete()
                File(ctx.filesDir, PREV_LOG_FILE_NAME).delete()
                File(ctx.filesDir, CRASH_FILE_NAME).delete()
            } catch (ex: Exception) {
                Log.e("KioskLogger", "Failed to clear logs", ex)
            }
        }
        i("KioskLogger", "Logs cleared")
    }
}
