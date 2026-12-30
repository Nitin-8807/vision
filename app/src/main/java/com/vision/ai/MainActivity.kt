package com.vision.ai
import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vision.ai.core.VisionCrashGuard
import com.vision.ai.core.VisionStateHub
import com.vision.ai.services.VisionForegroundService
import com.vision.ai.ui.VisionDashboardScreen
import com.vision.ai.voice.VisionVoicePipeline

class MainActivity : ComponentActivity() {
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        VisionForegroundService.start(this)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) { setShowWhenLocked(true); setTurnScreenOn(true) }
        VisionVoicePipeline.ensureTts(this)
        VisionForegroundService.start(this)
        val lastCrash = VisionCrashGuard.get(this)

        setContent {
            val palette by VisionStateHub.activeTheme.collectAsState()
            var crashText by remember { mutableStateOf(lastCrash) }
            val inf = rememberInfiniteTransition(label = "aurora")
            val drift by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(8000, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "drift")

            MaterialTheme(colorScheme = darkColorScheme(primary = palette.primary, background = Color(0xFF02050B), surface = palette.surface)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF02050B))) {
                    // Drifting Liquid Aurora Backdrop under the entire HUD!
                    Canvas(Modifier.fillMaxSize()) {
                        drawCircle(Brush.radialGradient(listOf(palette.primary.copy(0.24f), Color.Transparent), Offset(size.width * (0.18f + 0.55f * drift), size.height * 0.16f), size.width * 0.85f))
                        drawCircle(Brush.radialGradient(listOf(palette.secondary.copy(0.20f), Color.Transparent), Offset(size.width * (0.86f - 0.48f * drift), size.height * 0.55f), size.width * 0.78f))
                        drawCircle(Brush.radialGradient(listOf(palette.accent.copy(0.14f), Color.Transparent), Offset(size.width * 0.5f, size.height * 0.92f), size.width * 0.82f))
                    }
                    VisionDashboardScreen(
                        onRequestRuntimePerms = { requestRuntimePermissions() },
                        onRequestBatteryExemption = { requestBatteryOptimizationExemption() }
                    )
                    if (crashText != null) {
                        AlertDialog(
                            onDismissRequest = { VisionCrashGuard.clear(this@MainActivity); crashText = null },
                            title = { Text("Last Crash Trace") },
                            text = { Text(crashText!!.take(900), fontFamily = FontFamily.Monospace, fontSize = 10.5.sp) },
                            confirmButton = { TextButton({ VisionCrashGuard.clear(this@MainActivity); crashText = null }) { Text("OK") } }
                        )
                    }
                }
            }
        }
    }

    private fun requestRuntimePermissions() {
        val wanted = mutableListOf(Manifest.permission.RECORD_AUDIO, Manifest.permission.CAMERA)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            wanted += listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        } else wanted += Manifest.permission.READ_EXTERNAL_STORAGE
        val missing = wanted.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (missing.isNotEmpty()) permLauncher.launch(missing.toTypedArray())
    }

    @SuppressLint("BatteryLife")
    private fun requestBatteryOptimizationExemption() {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (!pm.isIgnoringBatteryOptimizations(packageName)) {
            try { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }
            catch (_: Exception) { startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        }
    }
}