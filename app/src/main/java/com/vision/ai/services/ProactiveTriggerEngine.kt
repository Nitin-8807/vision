package com.vision.ai.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.BatteryManager
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * Tasker/MacroDroid-style background trigger engine:
 * - Battery low (<15%) & charging state transitions
 * - Wi-Fi / Network connectivity changes (updates HybridBrainRouter live state)
 * - Periodic schedule check (Morning Brief reminder)
 */
class ProactiveTriggerEngine(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onProactiveSpeak: (String) -> Unit
) {
    private var batteryReceiver: BroadcastReceiver? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var scheduleJob: Job? = null
    private var lastLowBatteryAlerted = false
    private var lastChargingState: Boolean? = null
    private var lastBriefDayKey: String = ""

    fun start() {
        registerBatteryMonitor()
        registerNetworkMonitor()
        startScheduleLoop()
    }

    fun stop() {
        batteryReceiver?.let {
            try { context.unregisterReceiver(it) } catch (_: Exception) {}
        }
        batteryReceiver = null

        networkCallback?.let { cb ->
            try {
                context.getSystemService(ConnectivityManager::class.java)
                    ?.unregisterNetworkCallback(cb)
            } catch (_: Exception) {}
        }
        networkCallback = null

        scheduleJob?.cancel()
        scheduleJob = null
    }

    private fun registerBatteryMonitor() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                intent ?: return
                if (!VisionPrefs.isProactiveBatteryEnabled(context)) return
                val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                val pct = if (level >= 0 && scale > 0) (level * 100) / scale else return
                val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                    status == BatteryManager.BATTERY_STATUS_FULL

                if (lastChargingState != null && lastChargingState != charging) {
                    val msg = if (charging) "Charger connected ($pct%)." else "Charger disconnected ($pct%)."
                    VisionStateHub.pushProactiveAlert(msg)
                }
                lastChargingState = charging

                if (pct in 1..14 && !charging && !lastLowBatteryAlerted) {
                    lastLowBatteryAlerted = true
                    val alert = "Battery low alert: sirf $pct percent bachi hai."
                    VisionStateHub.pushProactiveAlert(alert)
                    onProactiveSpeak(alert)
                } else if (pct >= 25 || charging) {
                    lastLowBatteryAlerted = false
                }
            }
        }
        batteryReceiver = receiver
        context.registerReceiver(receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }

    private fun registerNetworkMonitor() {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        // Seed initial state immediately
        val initialOnline = cm.getNetworkCapabilities(cm.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
        VisionStateHub.setOnline(initialOnline)

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                VisionStateHub.setOnline(true)
                if (VisionPrefs.isProactiveWifiEnabled(context)) {
                    VisionStateHub.pushProactiveAlert("Network online — Gemini cloud router ready.")
                }
            }

            override fun onLost(network: Network) {
                val stillOnline = cm.getNetworkCapabilities(cm.activeNetwork)
                    ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                VisionStateHub.setOnline(stillOnline)
                if (!stillOnline && VisionPrefs.isProactiveWifiEnabled(context)) {
                    VisionStateHub.pushProactiveAlert("Network lost — switched to Offline Hybrid Brain.")
                }
            }
        }
        networkCallback = callback
        try {
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {}
    }

    private fun startScheduleLoop() {
        scheduleJob = scope.launch {
            while (isActive) {
                val cal = Calendar.getInstance()
                val hour = cal.get(Calendar.HOUR_OF_DAY)
                val dayKey = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
                if (hour == 8 && lastBriefDayKey != dayKey) {
                    lastBriefDayKey = dayKey
                    val msg = "Good morning! 8 AM daily brief ready hai."
                    VisionStateHub.pushProactiveAlert(msg)
                    onProactiveSpeak(msg)
                }
                delay(60_000L)
            }
        }
    }
}
