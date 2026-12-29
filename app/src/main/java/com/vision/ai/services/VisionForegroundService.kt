package com.vision.ai.services

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.content.ContextCompat
import com.vision.ai.MainActivity
import com.vision.ai.R
import com.vision.ai.core.VisionStateHub
import com.vision.ai.voice.OfflineNeuralTtsManager
import com.vision.ai.voice.VisionVoicePipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Play Services-style permanent START_STICKY foreground service hosting:
 * - ProactiveTriggerEngine (battery, charging, Wi-Fi, schedules)
 * - Optional wake-word / voice pipeline
 * - Shared Offline Neural TTS warm-up
 */
class VisionForegroundService : Service() {

    companion object {
        private const val CHANNEL_ID = "vision_core_persistent"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            val intent = Intent(context, VisionForegroundService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            } catch (_: Exception) {}
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, VisionForegroundService::class.java))
        }
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var triggerEngine: ProactiveTriggerEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    private var orb: com.vision.ai.overlay.FloatingOrb? = null

    private var wake: com.vision.ai.overlay.WakeWord? = null

    override fun onCreate() {
        super.onCreate()
        startSilentForeground()
        VisionStateHub.setServiceRunning(true)

        // Warm up offline neural TTS silently if model is installed
        if (OfflineNeuralTtsManager.isModelReady(this)) {
            serviceScope.launch(Dispatchers.IO) {
                OfflineNeuralTtsManager.ensureLoaded(this@VisionForegroundService)
            }
        }

        triggerEngine = ProactiveTriggerEngine(
            context = this,
            scope = serviceScope,
            onProactiveSpeak = { msg ->
                VisionVoicePipeline.speak(this, msg)
            }
        ).also { it.start() }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startSilentForeground()
        VisionStateHub.setServiceRunning(true)
        if (orb == null) orb = com.vision.ai.overlay.FloatingOrb(this, com.vision.ai.overlay.QuickCommands(this, serviceScope))
        orb?.show()
        if (wake == null && ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            wake = com.vision.ai.overlay.WakeWord(this, com.vision.ai.overlay.QuickCommands(this, serviceScope)).also { it.start() }
        }
        serviceScope.launch(Dispatchers.IO) { com.vision.ai.brain.LocalLlm.start(this@VisionForegroundService) }
        return START_STICKY
    }

    private fun startSilentForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "VISION Core Daemon",
                NotificationManager.IMPORTANCE_MIN
            ).apply {
                description = "Keeps VISION AI triggers and hybrid brain active."
                setShowBadge(false)
                enableLights(false)
                enableVibration(false)
            }
            nm.createNotificationChannel(ch)
        }

        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }

        val notif = builder
            .setContentTitle("VISION Core Active")
            .setContentText(VisionStateHub.statusLine.value)
            .setSmallIcon(R.drawable.ic_vision_notif)
            .setContentIntent(openIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasMic = ContextCompat.checkSelfPermission(
                this, Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            val fgsType = if (hasMic) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            }
            startForeground(NOTIF_ID, notif, fgsType)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        orb?.hide()
        wake?.stop()
        com.vision.ai.brain.LocalLlm.stop()
        triggerEngine?.stop()
        serviceScope.cancel()
        VisionStateHub.setServiceRunning(false)
    }
}
