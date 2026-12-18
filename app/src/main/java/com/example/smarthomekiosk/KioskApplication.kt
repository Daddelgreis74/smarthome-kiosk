package com.example.smarthomekiosk

import android.app.ActivityManager
import android.app.Application
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Process
import android.util.Log
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class KioskApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        KioskLogger.init(this)

        val versionName = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).versionName ?: "?"
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionName ?: "?"
            }
        } catch (_: Exception) { "?" }

        val mi = ActivityManager.MemoryInfo()
        val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        am.getMemoryInfo(mi)
        val freeMb = mi.availMem / (1024L * 1024L)
        val totalMb = mi.totalMem / (1024L * 1024L)

        KioskLogger.i(
            "KioskApplication",
            "App started v$versionName | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | RAM: ${freeMb}MB/${totalMb}MB"
        )
        KioskLogger.logNewSystemExitReasons(this)

        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("KioskApplication", "FATAL CRASH in thread ${thread.name}", throwable)
            try {
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val stackTrace = sw.toString()

                val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US).format(Date())
                val deviceInfo = "Time: $ts | App: v$versionName | Device: ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) | Thread: ${thread.name}"
                val fullReport = "$deviceInfo\n\n$stackTrace"

                KioskLogger.saveCrashReport(fullReport)

                val intent = Intent(this, CrashActivity::class.java).apply {
                    putExtra("error_message", throwable.localizedMessage ?: throwable.javaClass.simpleName)
                    putExtra("stack_trace", fullReport)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(intent)

                Process.killProcess(Process.myPid())
                System.exit(1)
            } catch (e: Exception) {
                Log.e("KioskApplication", "Error in crash handler", e)
                defaultHandler?.uncaughtException(thread, throwable)
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            try {
                val mi = ActivityManager.MemoryInfo()
                val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                am.getMemoryInfo(mi)
                val freeMb = mi.availMem / (1024L * 1024L)
                KioskLogger.w("Memory", "onTrimMemory(level=$level) | freeRAM=${freeMb}MB lowMemory=${mi.lowMemory}")
            } catch (_: Exception) {
                KioskLogger.w("Memory", "onTrimMemory(level=$level)")
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        try {
            val mi = ActivityManager.MemoryInfo()
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            am.getMemoryInfo(mi)
            val freeMb = mi.availMem / (1024L * 1024L)
            KioskLogger.e("Memory", "onLowMemory() triggered! freeRAM=${freeMb}MB")
        } catch (_: Exception) {
            KioskLogger.e("Memory", "onLowMemory() triggered!")
        }
    }
}
