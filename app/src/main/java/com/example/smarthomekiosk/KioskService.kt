package com.example.smarthomekiosk

import android.Manifest
import android.app.*
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.*
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.util.Locale

class KioskService : Service(), KioskHttpServer.KioskCommandListener {

    companion object {
        const val ACTION_WAKE_UP = "com.example.smarthomekiosk.ACTION_WAKE_UP"
        const val ACTION_SLEEP = "com.example.smarthomekiosk.ACTION_SLEEP"
        const val ACTION_RESET_IDLE = "com.example.smarthomekiosk.ACTION_RESET_IDLE"
        const val ACTION_RELOAD_WEBVIEW = "com.example.smarthomekiosk.ACTION_RELOAD_WEBVIEW"
        
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "kiosk_service_channel"
    }

    private lateinit var settings: KioskSettings
    private var httpServer: KioskHttpServer? = null
    private var nsdHelper: KioskNsdHelper? = null
    private var motionDetector: MotionDetector? = null
    
    private var wakeLock: PowerManager.WakeLock? = null
    private val handler = Handler(Looper.getMainLooper())
    private var isScreenOffState = false

    // Idle timer runnable
    private val idleRunnable = Runnable {
        Log.i("KioskService", "Idle timeout reached, turning screen off")
        onScreenOff()
    }

    // Local broadcast receiver to let MainActivity reset the idle timer on touch
    private val serviceReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_RESET_IDLE) {
                resetIdleTimer()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        try {
            settings = KioskSettings(this)
            
            startForegroundCompat()
            
            acquireCpuWakeLock()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(serviceReceiver, IntentFilter(ACTION_RESET_IDLE), RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(serviceReceiver, IntentFilter(ACTION_RESET_IDLE))
            }

            startNetworkServices()
            startMotionDetection()
            resetIdleTimer()
            
            Log.i("KioskService", "Service created successfully")
            KioskLogger.i("KioskService", "Service created successfully")
        } catch (t: Throwable) {
            Log.e("KioskService", "Error during KioskService onCreate", t)
            KioskLogger.e("KioskService", "Error during KioskService onCreate", t)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Handle explicit commands if sent via intent
        val command = intent?.getStringExtra("command")
        if (command == "RESTART_SERVICES") {
            KioskLogger.i("KioskService", "Restarting background services with new settings")
            try {
                stopNetworkServices()
                stopMotionDetection()
                startNetworkServices()
                startMotionDetection()
                resetIdleTimer()
            } catch (e: Exception) {
                KioskLogger.e("KioskService", "Error restarting services", e)
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            handler.removeCallbacks(idleRunnable)
            unregisterReceiver(serviceReceiver)
        } catch (e: Exception) {
            Log.w("KioskService", "Error unregistering receiver", e)
        }
        try {
            stopNetworkServices()
            stopMotionDetection()
            releaseCpuWakeLock()
        } catch (e: Exception) {
            Log.w("KioskService", "Error stopping services", e)
        }
        
        Log.i("KioskService", "Service destroyed")
        KioskLogger.i("KioskService", "Service destroyed")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onTimeout(startId: Int, fgsType: Int) {
        KioskLogger.w("KioskService", "Foreground service timeout (startId=$startId, fgsType=$fgsType) — stopping cleanly")
        stopSelf()
    }

    private fun startNetworkServices() {
        if (settings.kioskEnabled && settings.httpPassword.isNotEmpty()) {
            httpServer = KioskHttpServer(this, settings.httpPort, settings.httpPassword, this).apply {
                start()
            }
            if (settings.mdnsEnabled) {
                nsdHelper = KioskNsdHelper(this).apply {
                    registerService(settings.httpPort)
                }
            }
        }
    }

    private fun stopNetworkServices() {
        httpServer?.stop()
        httpServer = null
        nsdHelper?.unregisterService()
        nsdHelper = null
    }

    private fun startForegroundCompat() {
        createNotificationChannel()
        val notification = createNotification()
        
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val hasCameraPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val type = if (hasCameraPerm && settings.motionDetectionEnabled) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hasCameraPerm = ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                val type = if (hasCameraPerm && settings.motionDetectionEnabled) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA
                } else {
                    0
                }
                ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e("KioskService", "Failed to start foreground service with type, falling back", e)
            try {
                startForeground(NOTIFICATION_ID, notification)
            } catch (fallbackEx: Exception) {
                Log.e("KioskService", "Emergency fallback startForeground failed", fallbackEx)
            }
        }
    }

    private fun startMotionDetection() {
        if (settings.motionDetectionEnabled) {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                Log.w("KioskService", "Motion detection enabled but CAMERA permission not granted")
                return
            }
            try {
                motionDetector = MotionDetector(this) {
                    // On Motion callback
                    handler.post {
                        if (isScreenOffState) {
                            onScreenOn()
                        }
                        resetIdleTimer()
                    }
                }.apply {
                    sensitivity = settings.motionDetectionSensitivity
                    isDebugEnabled = settings.motionDetectionDebug
                    start()
                }
            } catch (e: Exception) {
                Log.e("KioskService", "Error initializing MotionDetector", e)
            }
        }
    }

    private fun stopMotionDetection() {
        motionDetector?.stop()
        motionDetector = null
    }

    private fun resetIdleTimer() {
        handler.removeCallbacks(idleRunnable)
        val timeoutMinutes = settings.screenTimeoutMinutes
        if (timeoutMinutes > 0 && !isScreenOffState) {
            val delayMs = timeoutMinutes * 60 * 1000L
            handler.postDelayed(idleRunnable, delayMs)
        }
    }

    private fun acquireCpuWakeLock() {
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "KioskApp::CpuWakeLock").apply {
                acquire()
            }
        } catch (e: Exception) {
            Log.e("KioskService", "Failed to acquire CpuWakeLock", e)
        }
    }

    private fun releaseCpuWakeLock() {
        if (wakeLock?.isHeld == true) {
            wakeLock?.release()
        }
        wakeLock = null
    }

    // KioskCommandListener implementation
    override fun onScreenOn() {
        Log.i("KioskService", "Screen On triggered")
        isScreenOffState = false
        
        // 1. Send broadcast to wake up MainActivity (dismisses fake standby)
        val wakeIntent = Intent(ACTION_WAKE_UP).apply { setPackage(packageName) }
        sendBroadcast(wakeIntent)
        
        // 2. Hardware Wake: Acquire temporary screen wake lock to light up display (if locked by system)
        try {
            val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
            @Suppress("DEPRECATION")
            val screenLock = pm.newWakeLock(
                PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
                "KioskApp::ScreenWakeLock"
            )
            screenLock.acquire(1000)
        } catch (e: Exception) {
            Log.e("KioskService", "Error acquiring screen wake lock", e)
        }
        
        // 3. Make sure MainActivity is brought to front
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Log.e("KioskService", "Error starting MainActivity from service", e)
        }
        
        resetIdleTimer()
    }

    override fun onScreenOff() {
        Log.i("KioskService", "Screen Off triggered")
        isScreenOffState = true
        handler.removeCallbacks(idleRunnable)

        val method = settings.screenOffMethod
        if (method == "admin" || method == "native") {
            val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
            val adminComponent = ComponentName(this, KioskDeviceAdminReceiver::class.java)
            if (dpm.isAdminActive(adminComponent)) {
                try {
                    dpm.lockNow()
                } catch (e: Exception) {
                    Log.e("KioskService", "DeviceAdmin Lock failed, falling back to Fake Standby", e)
                    val sleepIntent = Intent(ACTION_SLEEP).apply { setPackage(packageName) }
                    sendBroadcast(sleepIntent)
                }
            } else {
                Log.w("KioskService", "DeviceAdmin is not active, falling back to Fake Standby")
                val sleepIntent = Intent(ACTION_SLEEP).apply { setPackage(packageName) }
                sendBroadcast(sleepIntent)
            }
        } else if (method == "system") {
            Log.i("KioskService", "Screen off handled natively by Android system timeout")
        } else {
            val sleepIntent = Intent(ACTION_SLEEP).apply { setPackage(packageName) }
            sendBroadcast(sleepIntent)
        }
    }

    override fun onSetVolume(volume: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val targetVol = (volume * maxVol) / 100
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, AudioManager.FLAG_SHOW_UI)
    }

    override fun getDeviceInfoJson(): String {
        // Battery status
        val batteryIntent = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
        val chargeStatus = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val isCharging = chargeStatus == BatteryManager.BATTERY_STATUS_CHARGING || chargeStatus == BatteryManager.BATTERY_STATUS_FULL

        // Memory status
        val mi = ActivityManager.MemoryInfo()
        val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        activityManager.getMemoryInfo(mi)
        val freeMemoryBytes = mi.availMem
        val totalMemoryBytes = mi.totalMem

        // Volume status
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val volumePercent = if (maxVol > 0) ((curVol * 100.0) / maxVol).toInt().coerceIn(0, 100) else 0

        val appVersionName = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0)).versionName ?: "3.0"
            } else {
                @Suppress("DEPRECATION")
                packageManager.getPackageInfo(packageName, 0).versionName ?: "3.0"
            }
        } catch (e: Exception) {
            "3.0"
        }

        val json = JSONObject().apply {
            put("batteryLevel", batteryPct)
            put("isCharging", isCharging)
            put("isScreenOn", !isScreenOffState)
            put("screenOff", isScreenOffState)
            put("volumePercent", volumePercent)
            put("freeMemoryMb", freeMemoryBytes / (1024 * 1024))
            put("totalMemoryMb", totalMemoryBytes / (1024 * 1024))
            put("appVersion", appVersionName)
            put("androidVersion", Build.VERSION.RELEASE)
            put("androidApi", Build.VERSION.SDK_INT)
            put("model", Build.MODEL)
            put("dashboardUrl", settings.dashboardUrl)
            put("ignoreSslErrors", settings.ignoreSslErrors)
            put("pinProtectionEnabled", settings.pinProtectionEnabled)
            put("kioskEnabled", settings.kioskEnabled)
            put("screenTimeoutMinutes", settings.screenTimeoutMinutes)
            put("screenOffMethod", settings.screenOffMethod)
            put("motionDetectionEnabled", settings.motionDetectionEnabled)
            put("motionDetectionSensitivity", settings.motionDetectionSensitivity)
            put("mdnsEnabled", settings.mdnsEnabled)
        }
        return json.toString()
    }

    override fun onReloadWebView() {
        Log.i("KioskService", "WebView Reload triggered")
        val reloadIntent = Intent(ACTION_RELOAD_WEBVIEW).apply { setPackage(packageName) }
        sendBroadcast(reloadIntent)
    }

    override fun onUpdateSettings(updates: JSONObject) {
        KioskLogger.i("KioskService", "Updating settings remotely: $updates")
        var reloadNeeded = false
        var motionRestartNeeded = false
        var idleResetNeeded = false

        if (updates.has("dashboardUrl")) {
            val newUrl = updates.optString("dashboardUrl", settings.dashboardUrl)
            if (newUrl != settings.dashboardUrl) reloadNeeded = true
            settings.dashboardUrl = newUrl
        }
        if (updates.has("ignoreSslErrors")) {
            val newSsl = updates.optBoolean("ignoreSslErrors", settings.ignoreSslErrors)
            if (newSsl != settings.ignoreSslErrors) reloadNeeded = true
            settings.ignoreSslErrors = newSsl
        }
        if (updates.has("pinProtectionEnabled")) {
            settings.pinProtectionEnabled = updates.optBoolean("pinProtectionEnabled", settings.pinProtectionEnabled)
        }
        if (updates.has("kioskEnabled")) {
            settings.kioskEnabled = updates.optBoolean("kioskEnabled", settings.kioskEnabled)
        }
        if (updates.has("screenTimeoutMinutes")) {
            val newTimeout = updates.optInt("screenTimeoutMinutes", settings.screenTimeoutMinutes).coerceAtLeast(0)
            if (newTimeout != settings.screenTimeoutMinutes) idleResetNeeded = true
            settings.screenTimeoutMinutes = newTimeout
        }
        if (updates.has("screenOffMethod")) {
            val m = updates.optString("screenOffMethod", settings.screenOffMethod)
            if (m == "fake" || m == "system" || m == "admin") {
                if (m != settings.screenOffMethod) idleResetNeeded = true
                settings.screenOffMethod = m
            }
        }
        if (updates.has("motionDetectionEnabled")) {
            val enabled = updates.optBoolean("motionDetectionEnabled", settings.motionDetectionEnabled)
            if (enabled != settings.motionDetectionEnabled) motionRestartNeeded = true
            settings.motionDetectionEnabled = enabled
        }
        if (updates.has("motionDetectionSensitivity")) {
            val sens = updates.optInt("motionDetectionSensitivity", settings.motionDetectionSensitivity).coerceIn(10, 95)
            if (sens != settings.motionDetectionSensitivity) motionRestartNeeded = true
            settings.motionDetectionSensitivity = sens
        }

        if (motionRestartNeeded) {
            handler.post {
                stopMotionDetection()
                startMotionDetection()
            }
        }
        if (idleResetNeeded) {
            handler.post { resetIdleTimer() }
        }
        if (reloadNeeded) {
            val reloadIntent = Intent(ACTION_RELOAD_WEBVIEW).apply { setPackage(packageName) }
            sendBroadcast(reloadIntent)
        }
    }

    override fun getLogsJson(): String {
        val json = JSONObject().apply {
            put("exitReasons", KioskLogger.getSystemExitReasons(this@KioskService))
            put("latestCrash", KioskLogger.getLatestCrash(this@KioskService))
            put("appLogs", KioskLogger.getAppLogs(this@KioskService, 400))
            put("fullReport", KioskLogger.buildFullDiagnosticReport(this@KioskService))
        }
        return json.toString()
    }

    override fun onClearLogs() {
        KioskLogger.clearLogs(this@KioskService)
    }

    // Notification Channel for Foreground Service
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                "Kiosk Mode Service Channel",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(serviceChannel)
        }
    }

    private fun createNotification(): Notification {
        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Smarthome Kiosk")
            .setContentText("Kiosk background handler is active.")
            .setSmallIcon(android.R.drawable.ic_menu_info_details)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
}
