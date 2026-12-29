package com.vision.ai.control

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader
import java.lang.reflect.Method

enum class PrivilegeMode(val label: String) {
    ROOT("ROOT (su)"),
    SHIZUKU("SHIZUKU"),
    STANDARD("STANDARD (No Root)")
}

data class ShellResult(
    val ok: Boolean,
    val output: String,
    val mode: PrivilegeMode
)

/**
 * Privileged shell execution layer:
 * 1) Root (`su`) when available and allowed
 * 2) Shizuku API when running & permitted
 * 3) Safe Android Intent fallback when unrooted
 */
object SystemShellExecutor {

    private val BLOCKED_PATTERNS = listOf(
        Regex("(?i)\\brm\\s+-rf\\s+/($|\\s|system|data|vendor)"),
        Regex("(?i)\\bmkfs\\b"),
        Regex("(?i)\\bdd\\s+if="),
        Regex("(?i)\\breboot\\s+bootloader\\b"),
        Regex("(?i)\\bfactory\\s+reset\\b")
    )

    fun isRootAvailable(): Boolean {
        val paths = listOf(
            "/system/bin/su",
            "/system/xbin/su",
            "/sbin/su",
            "/su/bin/su",
            "/data/adb/magisk/magisk"
        )
        return paths.any { java.io.File(it).exists() }
    }

    fun isShizukuReady(): Boolean {
        return try {
            Shizuku.pingBinder() &&
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) {
            false
        }
    }

    fun isShizukuRunning(): Boolean {
        return try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
    }

    fun requestShizukuPermission(requestCode: Int = 9001): Boolean {
        return try {
            if (!Shizuku.pingBinder()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) return true
            Shizuku.requestPermission(requestCode)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun currentPrivilegeMode(): PrivilegeMode = when {
        isRootAvailable() -> PrivilegeMode.ROOT
        isShizukuReady() -> PrivilegeMode.SHIZUKU
        else -> PrivilegeMode.STANDARD
    }

    fun execute(context: Context, command: String): ShellResult {
        val cmd = command.trim()
        if (cmd.isEmpty()) {
            return ShellResult(false, "Empty command", currentPrivilegeMode())
        }
        if (BLOCKED_PATTERNS.any { it.containsMatchIn(cmd) }) {
            return ShellResult(false, "Blocked destructive shell command for safety.", currentPrivilegeMode())
        }

        if (isRootAvailable()) {
            val rootRes = runSu(cmd)
            if (rootRes.ok) return rootRes
        }

        if (isShizukuReady()) {
            val shizukuRes = runViaShizuku(cmd)
            if (shizukuRes.ok) return shizukuRes
        }

        return fallbackIntent(context, cmd)
    }

    private fun runSu(command: String): ShellResult {
        return try {
            val proc = ProcessBuilder("su", "-c", command)
                .redirectErrorStream(true)
                .start()
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            val code = proc.waitFor()
            ShellResult(code == 0, out.trim().take(2000), PrivilegeMode.ROOT)
        } catch (e: Exception) {
            ShellResult(false, "su failed: ${e.message}", PrivilegeMode.ROOT)
        }
    }

    private fun runViaShizuku(command: String): ShellResult {
        return try {
            // Shizuku.newProcess is private in Shizuku 13.x; invoke reflectively with safe fallback
            val method: Method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val proc = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val out = BufferedReader(InputStreamReader(proc.inputStream)).use { it.readText() }
            val err = BufferedReader(InputStreamReader(proc.errorStream)).use { it.readText() }
            val code = proc.waitFor()
            val combined = (out + if (err.isNotBlank()) "\n$err" else "").trim().take(2000)
            ShellResult(code == 0, combined, PrivilegeMode.SHIZUKU)
        } catch (t: Throwable) {
            ShellResult(false, "Shizuku exec unavailable: ${t.message}", PrivilegeMode.SHIZUKU)
        }
    }

    private fun fallbackIntent(context: Context, cmd: String): ShellResult {
        val lower = cmd.lowercase()
        return when {
            "svc wifi" in lower -> {
                val ok = DeviceController.openSettings(context, Settings.ACTION_WIFI_SETTINGS)
                ShellResult(ok, "Unrooted: opened Wi-Fi settings.", PrivilegeMode.STANDARD)
            }
            "svc bluetooth" in lower || "bluetooth" in lower -> {
                val ok = DeviceController.openSettings(context, Settings.ACTION_BLUETOOTH_SETTINGS)
                ShellResult(ok, "Unrooted: opened Bluetooth settings.", PrivilegeMode.STANDARD)
            }
            "screen_brightness" in lower -> {
                val ok = DeviceController.openSettings(context, Settings.ACTION_DISPLAY_SETTINGS)
                ShellResult(ok, "Unrooted: opened Display settings.", PrivilegeMode.STANDARD)
            }
            lower.startsWith("input keyevent 3") -> {
                val ok = VisionAccessibilityService.instance?.pressHome() ?: false
                ShellResult(ok, if (ok) "Home pressed via Accessibility." else "Accessibility OFF.", PrivilegeMode.STANDARD)
            }
            lower.startsWith("input keyevent 4") -> {
                val ok = VisionAccessibilityService.instance?.pressBack() ?: false
                ShellResult(ok, if (ok) "Back pressed via Accessibility." else "Accessibility OFF.", PrivilegeMode.STANDARD)
            }
            else -> ShellResult(
                false,
                "Root/Shizuku required for shell command: $cmd",
                PrivilegeMode.STANDARD
            )
        }
    }
}
