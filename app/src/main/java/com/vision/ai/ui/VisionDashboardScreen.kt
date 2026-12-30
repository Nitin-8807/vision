package com.vision.ai.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.vision.ai.brain.VisionAgentEngine
import com.vision.ai.control.DeviceController
import com.vision.ai.control.SystemShellExecutor
import com.vision.ai.control.VisionAccessibilityService
import com.vision.ai.control.VisionNotificationService
import com.vision.ai.core.AgentState
import com.vision.ai.core.HudThemes
import com.vision.ai.core.SecureKeyVault
import com.vision.ai.core.VisionMemory
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub
import com.vision.ai.services.VisionForegroundService
import com.vision.ai.skills.GitHubSkillInstaller
import com.vision.ai.skills.LocalFileSearch
import com.vision.ai.skills.SkillRegistry
import com.vision.ai.voice.OfflineNeuralTtsManager
import com.vision.ai.voice.VisionVoicePipeline
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private enum class VisionTab(val label: String) {
    CORE("CORE"),
    AGENT("AGENT"),
    SETTINGS("SETTINGS")
}

@Composable
fun VisionDashboardScreen(
    onRequestRuntimePerms: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val palette by VisionStateHub.activeTheme.collectAsState()
    val agentState by VisionStateHub.agentState.collectAsState()
    val statusLine by VisionStateHub.statusLine.collectAsState()
    val lastResponse by VisionStateHub.lastResponse.collectAsState()
    val amplitude by VisionStateHub.voiceAmplitude.collectAsState()
    val isOnline by VisionStateHub.isOnline.collectAsState()
    val activeBrain by VisionStateHub.activeBrain.collectAsState()
    val serviceRunning by VisionStateHub.serviceRunning.collectAsState()
    val stepLogs by VisionStateHub.stepLogs.collectAsState()
    val notifications by VisionStateHub.notifications.collectAsState()
    val alerts by VisionStateHub.proactiveAlerts.collectAsState()
    val activeGoal by VisionStateHub.activeGoal.collectAsState()
    val skillsVersion by VisionStateHub.skillsVersion.collectAsState()

    var currentTab by remember { mutableStateOf(VisionTab.CORE) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        // Top Telemetry Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                Text(
                    "VISION AI",
                    color = palette.primary,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.sp
                )
                Text(
                    "${if (isOnline) "ONLINE" else "OFFLINE"} • ${activeBrain.label}",
                    color = if (isOnline) Color(0xFF00E676) else Color(0xFFFFC107),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (serviceRunning) Color(0x2200E676) else Color(0x22FF5252))
                        .border(1.dp, if (serviceRunning) Color(0xFF00E676) else Color(0xFFFF5252), RoundedCornerShape(12.dp))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        if (serviceRunning) "DAEMON ON" else "DAEMON OFF",
                        color = if (serviceRunning) Color(0xFF00E676) else Color(0xFFFF5252),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // Navigation Tabs
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            VisionTab.entries.forEach { tab ->
                val selected = currentTab == tab
                val icon = when (tab) {
                    VisionTab.CORE -> Icons.Default.AutoAwesome
                    VisionTab.AGENT -> Icons.Default.Psychology
                    VisionTab.SETTINGS -> Icons.Default.Settings
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) palette.primary.copy(alpha = 0.22f) else palette.surface.copy(alpha = 0.72f))
                        .border(1.dp, if (selected) palette.primary else palette.primary.copy(alpha = 0.18f), RoundedCornerShape(10.dp))
                        .clickable { currentTab = tab }
                        .padding(vertical = 7.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(icon, contentDescription = tab.label, tint = if (selected) palette.primary else palette.textMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, color = if (selected) palette.primary else palette.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                }
            }
        }
        // Main Body
        Box(modifier = Modifier.weight(1f)) {
            when (currentTab) {
                VisionTab.CORE -> CoreHudTab(
                    context = context,
                    palette = palette,
                    agentState = agentState,
                    statusLine = statusLine,
                    lastResponse = lastResponse,
                    amplitude = amplitude,
                    activeGoal = activeGoal,
                    alerts = alerts
                )
                VisionTab.AGENT -> AgentSkillsTab(
                    context = context,
                    palette = palette,
                    stepLogs = stepLogs,
                    skillsVersion = skillsVersion
                )
                VisionTab.SETTINGS -> Column {
                    var section by remember { mutableStateOf("PHONE") }
                    Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("PHONE", "AI", "OFFLINE", "VOICE", "DOWNLOADS", "BROWSE", "LOOK").forEach { name ->
                            CyberChip(name, palette, selected = section == name) { section = name }
                        }
                    }
                    when (section) {
                        "PHONE" -> SystemDashboardTab(context, palette, serviceRunning, notifications, onRequestRuntimePerms, onRequestBatteryExemption)
                        "OFFLINE" -> OfflineModelsSheet(palette = palette) {}
                        "DOWNLOADS" -> DownloadsScreen(palette)
                        "BROWSE" -> BrowseScreen(palette)
                        else -> key(section) { BrainVoiceTab(context, palette, scope, section) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CoreHudTab(
    context: Context,
    palette: com.vision.ai.core.HudThemePalette,
    agentState: AgentState,
    statusLine: String,
    lastResponse: String,
    amplitude: Float,
    activeGoal: String?,
    alerts: List<String>
) {
    var cmdText by remember { mutableStateOf("") }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HologramOrbCanvas(state = agentState, amplitude = amplitude, palette = palette, height = 240.dp)

        Text(
            text = statusLine,
            color = palette.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.8.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )

        // Floating ReAct Active Goal Pill
        if (activeGoal != null) {
            GlassCard(palette, borderColor = Color(0xFFFFC107)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AUTONOMOUS GOAL ACTIVE", color = Color(0xFFFFC107), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                        Text(activeGoal, color = palette.textPrimary, fontSize = 12.sp)
                    }
                    IconButton(onClick = { VisionAgentEngine.cancel(context) }) {
                        Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color(0xFFFF5252))
                    }
                }
            }
        }

        // Response HUD Card
        GlassCard(palette) {
            SectionHeader("Live Output", palette)
            Text(lastResponse, color = palette.textPrimary, fontSize = 13.sp, lineHeight = 19.sp)
        }

        // Voice / Text Command Bar with Barge-in
        GlassCard(palette) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = cmdText,
                    onValueChange = { cmdText = it },
                    placeholder = { Text("Speak or type goal / command...", color = palette.textMuted, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = palette.primary.copy(alpha = 0.3f),
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    )
                )
                IconButton(
                    onClick = {
                        VisionVoicePipeline.startListening(
                            context = context,
                            onResult = { heard ->
                                VisionAgentEngine.submitGoal(context, heard)
                            },
                            onError = { err ->
                                Toast.makeText(context, err, Toast.LENGTH_SHORT).show()
                            }
                        )
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0x3300E676))
                ) {
                    Icon(Icons.Default.Mic, contentDescription = "Speak", tint = Color(0xFF00E676))
                }
                IconButton(
                    onClick = {
                        if (cmdText.isNotBlank()) {
                            val q = cmdText.trim()
                            cmdText = ""
                            VisionAgentEngine.submitGoal(context, q)
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(palette.primary.copy(alpha = 0.25f))
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Send", tint = palette.primary)
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf("Torch on", "Torch off", "Battery", "Notifications", "Movie time", "Find PDF", "Time", "Open camera", "Open hotspot").forEach { chip ->
                    CyberChip(chip, palette) { VisionAgentEngine.submitGoal(context, chip) }
                }
            }
        }

        if (alerts.isNotEmpty()) {
            GlassCard(palette, borderColor = Color(0x66FFC107)) {
                SectionHeader("Proactive Alerts", palette)
                alerts.take(4).forEach {
                    Text(it, color = Color(0xFFFDE68A), fontSize = 11.sp, modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AgentSkillsTab(
    context: Context,
    palette: com.vision.ai.core.HudThemePalette,
    stepLogs: List<com.vision.ai.core.AgentStepLog>,
    skillsVersion: Int
) {
    val scope = rememberCoroutineScope()
    var goalInput by remember { mutableStateOf("") }
    var githubInput by remember { mutableStateOf("") }
    var installStatus by remember { mutableStateOf("") }
    var fileQuery by remember { mutableStateOf("") }
    var fileResultsText by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf(false) }

    val skills = remember(skillsVersion) { SkillRegistry.getAllSkills(context) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Autonomous ReAct Goal Runner
        GlassCard(palette) {
            SectionHeader("Autonomous ReAct Agent (AppAgent)", palette, "Observe → Think → Act → Verify (max 12 steps)")
            OutlinedTextField(
                value = goalInput,
                onValueChange = { goalInput = it },
                placeholder = { Text("e.g. Check latest WhatsApp message from Mom & reply...", color = palette.textMuted, fontSize = 12.sp) },
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.primary,
                    unfocusedBorderColor = palette.primary.copy(alpha = 0.3f),
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (goalInput.isNotBlank()) VisionAgentEngine.submitGoal(context, goalInput.trim()) },
                    colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("RUN GOAL", color = Color.Black, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(onClick = { VisionAgentEngine.cancel(context) }) {
                    Text("STOP", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                }
            }
        }

        // Live Step Trace HUD
        GlassCard(palette) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                SectionHeader("ReAct Step Log (${stepLogs.size})", palette)
                Text(
                    "CLEAR",
                    color = palette.textMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.clickable { VisionStateHub.clearStepLogs() }
                )
            }
            if (stepLogs.isEmpty()) {
                Text("No steps executed yet.", color = palette.textMuted, fontSize = 12.sp)
            } else {
                stepLogs.takeLast(8).reversed().forEach { log ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(palette.surfaceElevated)
                            .padding(8.dp)
                    ) {
                        Text(
                            "#${log.step} [${log.timestamp}] ${log.action.uppercase()} — ${if (log.ok) "OK" else "FAIL"}",
                            color = if (log.ok) Color(0xFF00E676) else Color(0xFFFF5252),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        if (log.thought.isNotBlank()) Text("Thought: ${log.thought}", color = palette.textMuted, fontSize = 11.sp)
                        Text(log.outcome, color = palette.textPrimary, fontSize = 11.sp)
                    }
                }
            }
        }

        // GitHub Skill Installer (declarative JSON / SKILL.md)
        GlassCard(palette, borderColor = palette.accent.copy(alpha = 0.45f)) {
            SectionHeader(
                "GitHub Skill Installer",
                palette,
                "Paste any owner/repo or raw skill.json / SKILL.md URL (safe declarative import)"
            )
            OutlinedTextField(
                value = githubInput,
                onValueChange = { githubInput = it },
                placeholder = { Text("owner/repo  or  https://raw.../SKILL.md", color = palette.textMuted, fontSize = 12.sp) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.accent.copy(alpha = 0.3f),
                    focusedTextColor = palette.textPrimary,
                    unfocusedTextColor = palette.textPrimary
                )
            )
            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !installing && githubInput.isNotBlank(),
                onClick = {
                    installing = true
                    installStatus = "Fetching skill from GitHub..."
                    scope.launch {
                        val res = GitHubSkillInstaller.installFromInput(context, githubInput)
                        installing = false
                        installStatus = if (res.isSuccess) {
                            val s = res.getOrThrow()
                            githubInput = ""
                            "Installed '${s.name}' from ${s.source}!"
                        } else {
                            "Error: ${res.exceptionOrNull()?.message}"
                        }
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Download, contentDescription = null, tint = Color.Black, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (installing) "INSTALLING..." else "INSTALL SKILL FROM GITHUB", color = Color.Black, fontWeight = FontWeight.Bold)
            }
            if (installStatus.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    installStatus,
                    color = if (installStatus.startsWith("Error")) Color(0xFFFF5252) else Color(0xFF00E676),
                    fontSize = 11.sp
                )
            }
        }

        // Local Semantic File Search
        GlassCard(palette) {
            SectionHeader("Local Semantic File Search", palette, "PDFs, APKs, images, docs on device storage")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(
                    value = fileQuery,
                    onValueChange = { fileQuery = it },
                    placeholder = { Text("resume pdf, apk, photo...", color = palette.textMuted, fontSize = 12.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = palette.primary,
                        unfocusedBorderColor = palette.primary.copy(alpha = 0.3f),
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary
                    )
                )
                IconButton(
                    onClick = {
                        scope.launch(Dispatchers.IO) {
                            val found = LocalFileSearch.search(context, fileQuery)
                            val text = LocalFileSearch.formatSummary(found, fileQuery)
                            withContext(Dispatchers.Main) { fileResultsText = text }
                        }
                    }
                ) {
                    Icon(Icons.Default.Search, contentDescription = "Search", tint = palette.primary)
                }
            }
            if (fileResultsText.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(fileResultsText, color = palette.textPrimary, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            }
        }

        // Installed Skills Registry
        GlassCard(palette) {
            SectionHeader("Skill Registry (${skills.size})", palette)
            skills.forEach { skill ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(palette.surfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skill.name, color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(skill.description, color = palette.textMuted, fontSize = 11.sp)
                        Text(skill.source, color = palette.primary.copy(alpha = 0.8f), fontSize = 10.sp)
                    }
                    if (!skill.isBuiltIn) {
                        Switch(
                            checked = skill.enabled,
                            onCheckedChange = { SkillRegistry.toggleCustomSkill(context, skill.id, it) },
                            colors = SwitchDefaults.colors(checkedThumbColor = palette.primary)
                        )
                        IconButton(onClick = { SkillRegistry.deleteCustomSkill(context, skill.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun BrainVoiceTab(
    context: Context,
    palette: com.vision.ai.core.HudThemePalette,
    scope: kotlinx.coroutines.CoroutineScope,
    section: String
) {
    var geminiKey by remember { mutableStateOf(SecureKeyVault.get(context, SecureKeyVault.KEY_GEMINI)) }
    var geminiModel by remember { mutableStateOf(VisionPrefs.getGeminiModel(context)) }
    var openAiKey by remember { mutableStateOf(SecureKeyVault.get(context, SecureKeyVault.KEY_OPENAI_COMPAT)) }
    var openAiUrl by remember { mutableStateOf(VisionPrefs.getOpenAiUrl(context)) }
    var openAiModel by remember { mutableStateOf(VisionPrefs.getOpenAiModel(context)) }
    var githubToken by remember { mutableStateOf(SecureKeyVault.get(context, SecureKeyVault.KEY_GITHUB_TOKEN)) }
    var forceOffline by remember { mutableStateOf(VisionPrefs.isForceOffline(context)) }

    var neuralReady by remember { mutableStateOf(OfflineNeuralTtsManager.isModelReady(context)) }
    var downloading by remember { mutableStateOf(OfflineNeuralTtsManager.isDownloading) }
    var dlProgress by remember { mutableFloatStateOf(0f) }
    var dlStatus by remember { mutableStateOf(if (neuralReady) "READY • ${OfflineNeuralTtsManager.getInstalledSizeMb(context)} MB • 24 kHz" else "Not downloaded (~123 MB one-time)") }
    var speakerId by remember { mutableIntStateOf(VisionPrefs.getNeuralSpeakerId(context)) }
    var speed by remember { mutableFloatStateOf(VisionPrefs.getNeuralSpeed(context)) }
    var steps by remember { mutableIntStateOf(VisionPrefs.getNeuralSteps(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 7-Color Open-Source Merged HUD Themes
        if (section == "LOOK") GlassCard(palette) {
            SectionHeader("HUD Colour", palette)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HudThemes.ALL.forEach { preset ->
                    CyberChip(preset.name, palette, selected = palette.id == preset.id) {
                        VisionPrefs.setThemeId(context, preset.id)
                        VisionStateHub.setActiveTheme(preset)
                    }
                }
            }
        }

        // Offline Hyper-Realistic Neural Voice (Supertonic 3)
        if (section == "VOICE") GlassCard(palette) {
            SectionHeader("Kokoro Voice", palette)
            var dir by remember { mutableStateOf(com.vision.ai.models.ModelHub.selected(context, "tts_dir")) }
            val kokoro = com.vision.ai.offline.OfflinePaths.ttsKokoroDir(context)
            val dlState by com.vision.ai.offline.ResumableModelDownloader.state.collectAsState()
            if (kokoro.walkTopDown().none { it.name == "voices.bin" }) {
                Button(onClick = {
                    val spec = com.vision.ai.offline.OfflineModelCatalog.VOICE_MODELS.first { it.id == "kokoro_82m_int8" }
                    com.vision.ai.offline.ResumableModelDownloader.start(context, spec) {}
                }) { Text("DOWNLOAD KOKORO (130 MB)") }
                Text(dlState.message, color = palette.textMuted, fontSize = 11.sp)
            } else {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Hindi F" to "31", "Hindi M" to "33", "English M" to "11").forEach { (label, sid) ->
                        CyberChip(label, palette, selected = dir == kokoro.path && com.vision.ai.models.ModelHub.selected(context, "tts_sid") == sid) {
                            com.vision.ai.models.ModelHub.select(context, "tts_sid", sid)
                            com.vision.ai.models.ModelHub.select(context, "tts_dir", kokoro.path)
                            dir = kokoro.path
                            VisionVoicePipeline.speak(context, "Kokoro voice ready.")
                        }
                    }
                }
            }
            if (dir.isNotEmpty()) TextButton(onClick = { com.vision.ai.models.ModelHub.select(context, "tts_dir", ""); dir = "" }) { Text("SUPERTONIC PAR WAPAS") }
        }
        if (section == "VOICE") GlassCard(palette, borderColor = Color(0x6600E676)) {
            SectionHeader("Offline Neural Voice (Supertonic 3 • 24 kHz)", palette, "Hindi + English, 10 studio voices, 100% offline after download")
            Text(dlStatus, color = if (neuralReady) Color(0xFF00E676) else Color(0xFFFFC107), fontSize = 12.sp)
            if (downloading) {
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { dlProgress },
                    modifier = Modifier.fillMaxWidth(),
                    color = Color(0xFF00E676),
                    trackColor = palette.surfaceElevated
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        when {
                            downloading -> OfflineNeuralTtsManager.cancelDownload()
                            neuralReady -> {
                                OfflineNeuralTtsManager.deleteModel(context)
                                neuralReady = false
                                dlStatus = "Deleted. Tap to download again."
                            }
                            else -> {
                                downloading = true
                                scope.launch {
                                    val res = OfflineNeuralTtsManager.downloadAndInstall(context) { pct, msg ->
                                        dlProgress = pct / 100f
                                        dlStatus = msg
                                    }
                                    downloading = false
                                    neuralReady = OfflineNeuralTtsManager.isModelReady(context)
                                    dlStatus = if (res.isSuccess) {
                                        "READY • ${OfflineNeuralTtsManager.getInstalledSizeMb(context)} MB • 24 kHz"
                                    } else {
                                        "Error: ${res.exceptionOrNull()?.message}"
                                    }
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (downloading) Color(0xFFDC2626) else if (neuralReady) Color(0xFF334155) else Color(0xFF00E676)
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        when {
                            downloading -> "CANCEL"
                            neuralReady -> "DELETE MODEL"
                            else -> "DOWNLOAD (123 MB)"
                        },
                        color = if (neuralReady || downloading) Color.White else Color.Black,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp
                    )
                }
                OutlinedButton(
                    onClick = {
                        VisionVoicePipeline.speak(
                            context,
                            "नमस्ते! मैं विज़न हूँ। अब मेरा ऑनलाइन और ऑफ़लाइन हाइब्रिड दिमाग पूरी तरह सक्रिय है।"
                        )
                    }
                ) {
                    Text("TEST", color = palette.primary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("Voice Preset", color = palette.textMuted, fontSize = 11.sp)
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OfflineNeuralTtsManager.VOICES.forEach { v ->
                    CyberChip(v.label, palette, selected = speakerId == v.sid) {
                        speakerId = v.sid
                        VisionPrefs.setNeuralSpeakerId(context, v.sid)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(String.format(Locale.US, "Speed: %.2fx | Quality: %d steps", speed, steps), color = palette.textMuted, fontSize = 11.sp)
            Slider(
                value = speed,
                onValueChange = { speed = it; VisionPrefs.setNeuralSpeed(context, it) },
                valueRange = 0.75f..1.45f,
                colors = SliderDefaults.colors(thumbColor = palette.primary, activeTrackColor = palette.primary)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(5 to "Fast (5)", 8 to "Realistic (8)", 12 to "Ultra (12)").forEach { (s, lbl) ->
                    CyberChip(lbl, palette, selected = steps == s) {
                        steps = s
                        VisionPrefs.setNeuralSteps(context, s)
                    }
                }
            }
        }

        // Hybrid Brain Router & Encrypted Key Vault
        if (section == "AI") GlassCard(palette) {
            SectionHeader("Hybrid Brain Router (Encrypted Vault)", palette, "Android Keystore AES-256-GCM")
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Force Offline Mode", color = palette.textPrimary, fontSize = 13.sp)
                Switch(
                    checked = forceOffline,
                    onCheckedChange = {
                        forceOffline = it
                        VisionPrefs.setForceOffline(context, it)
                    }
                )
            }
            Spacer(Modifier.height(6.dp))
            VaultField("Gemini API Key", geminiKey, palette, true) { geminiKey = it }
            VaultField("Gemini Model", geminiModel, palette, false) { geminiModel = it }
            VaultField("OpenAI-Compat Key (OpenRouter/NVIDIA)", openAiKey, palette, true) { openAiKey = it }
            VaultField("OpenAI-Compat URL", openAiUrl, palette, false) { openAiUrl = it }
            VaultField("OpenAI-Compat Model", openAiModel, palette, false) { openAiModel = it }
            VaultField("Optional GitHub Token (Private Skills)", githubToken, palette, true) { githubToken = it }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    SecureKeyVault.put(context, SecureKeyVault.KEY_GEMINI, geminiKey)
                    VisionPrefs.setGeminiModel(context, geminiModel)
                    SecureKeyVault.put(context, SecureKeyVault.KEY_OPENAI_COMPAT, openAiKey)
                    VisionPrefs.setOpenAiUrl(context, openAiUrl)
                    VisionPrefs.setOpenAiModel(context, openAiModel)
                    SecureKeyVault.put(context, SecureKeyVault.KEY_GITHUB_TOKEN, githubToken)
                    Toast.makeText(context, "Encrypted Vault & Router Saved!", Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.primary),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("SAVE ENCRYPTED CONFIG", color = Color.Black, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun VaultField(
    label: String,
    value: String,
    palette: com.vision.ai.core.HudThemePalette,
    secret: Boolean,
    onChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, color = palette.textMuted, fontSize = 11.sp) },
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = palette.primary,
            unfocusedBorderColor = palette.primary.copy(alpha = 0.25f),
            focusedTextColor = palette.textPrimary,
            unfocusedTextColor = palette.textPrimary
        )
    )
}

@Composable
private fun SystemDashboardTab(
    context: Context,
    palette: com.vision.ai.core.HudThemePalette,
    serviceRunning: Boolean,
    notifications: List<com.vision.ai.core.NotificationEntry>,
    onRequestRuntimePerms: () -> Unit,
    onRequestBatteryExemption: () -> Unit
) {
    val pm = context.getSystemService(PowerManager::class.java)
    val batteryBypass = pm?.isIgnoringBatteryOptimizations(context.packageName) == true
    val accOk = VisionAccessibilityService.instance != null
    val notifOk = VisionNotificationService.instance != null
    val overlayOk = Settings.canDrawOverlays(context)
    val micOk = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    val rootOk = SystemShellExecutor.isRootAvailable()
    val shizukuOk = SystemShellExecutor.isShizukuReady()

    var proBattery by remember { mutableStateOf(VisionPrefs.isProactiveBatteryEnabled(context)) }
    var proWifi by remember { mutableStateOf(VisionPrefs.isProactiveWifiEnabled(context)) }
    var proNotif by remember { mutableStateOf(VisionPrefs.isProactiveNotifEnabled(context)) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlassCard(palette) {
            SectionHeader("System Permissions & Status", palette, "Green = Active • Tap action to grant")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                StatusBadgeRow(
                    "Foreground Brain Daemon",
                    serviceRunning,
                    if (serviceRunning) "START_STICKY active" else "Stopped",
                    palette,
                    if (serviceRunning) "RESTART" else "START"
                ) { VisionForegroundService.start(context) }

                StatusBadgeRow(
                    "Accessibility Service",
                    accOk,
                    if (accOk) "UI XML + Gestures + Screenshot ready" else "Required for autonomous control",
                    palette,
                    "OPEN"
                ) { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

                StatusBadgeRow(
                    "Notification Access",
                    notifOk,
                    if (notifOk) "${notifications.size} buffered (inline reply ready)" else "Required to read/reply notifications",
                    palette,
                    "OPEN"
                ) { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

                StatusBadgeRow(
                    "Overlay Permission",
                    overlayOk,
                    if (overlayOk) "Allowed" else "Needed for floating HUD",
                    palette,
                    "GRANT"
                ) {
                    context.startActivity(
                        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    )
                }

                StatusBadgeRow(
                    "Battery Optimization Bypass",
                    batteryBypass,
                    if (batteryBypass) "Unrestricted background run" else "System may kill service",
                    palette,
                    "BYPASS"
                ) { onRequestBatteryExemption() }

                StatusBadgeRow(
                    "Microphone & Runtime Perms",
                    micOk,
                    if (micOk) "Granted" else "Tap to allow Mic / Camera / Media",
                    palette,
                    "ALLOW"
                ) { onRequestRuntimePerms() }

                StatusBadgeRow(
                    "Root / Shizuku Privilege",
                    rootOk || shizukuOk,
                    "Root: ${if (rootOk) "YES" else "NO"} • Shizuku: ${if (shizukuOk) "READY" else if (SystemShellExecutor.isShizukuRunning()) "PERM NEEDED" else "OFF"}",
                    palette,
                    "SHIZUKU"
                ) {
                    if (!SystemShellExecutor.requestShizukuPermission()) {
                        Toast.makeText(context, "Shizuku service not running. Standard Intents active.", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }

        GlassCard(palette) {
            SectionHeader("Proactive Trigger Engine", palette)
            TriggerToggle("Low Battery (<15%) & Charger", proBattery) {
                proBattery = it; VisionPrefs.setProactiveBatteryEnabled(context, it)
            }
            TriggerToggle("Network Online / Offline Switch", proWifi) {
                proWifi = it; VisionPrefs.setProactiveWifiEnabled(context, it)
            }
            TriggerToggle("Urgent Notification Alerts", proNotif) {
                proNotif = it; VisionPrefs.setProactiveNotifEnabled(context, it)
            }
        }

        GlassCard(palette) {
            val (batPct, charging) = DeviceController.getBatteryInfo(context)
            SectionHeader("Diagnostics (Doctor)", palette)
            Text(
                "Battery: $batPct% ${if (charging) "(Charging)" else ""}\n" +
                    "Keys Vault: ${SecureKeyVault.summary(context)}\n" +
                    "Shell Mode: ${SystemShellExecutor.currentPrivilegeMode().label}\n\n" +
                    "Recent Traces:\n${VisionMemory.getTracesSummary(context)}",
                color = palette.textPrimary,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    VisionMemory.clearAll(context)
                    Toast.makeText(context, "Memory & traces cleared.", Toast.LENGTH_SHORT).show()
                }
            ) {
                Text("CLEAR MEMORY & TRACES", color = Color(0xFFFF5252), fontSize = 11.sp)
            }
        }

        if (notifications.isNotEmpty()) {
            GlassCard(palette) {
                SectionHeader("Recent Notifications (${notifications.size})", palette)
                notifications.take(5).forEach { n ->
                    Text(
                        "• [${n.appName}] ${n.title}: ${n.text}${if (n.canReply) " (replyable)" else ""}",
                        color = palette.textPrimary,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(vertical = 2.dp)
                    )
                }
            }
        }

        GlassCard(palette, borderColor = palette.primary.copy(alpha = 0.2f)) {
            SectionHeader("Assistant", palette)
            var orb by remember { mutableStateOf(VisionPrefs.isFloatingOrbEnabled(context)) }
            var cursor by remember { mutableStateOf(VisionPrefs.isHoloCursorEnabled(context)) }
            var ultron by remember { mutableStateOf(VisionPrefs.isUltronPersona(context)) }
            var alwaysListening by remember { mutableStateOf(VisionPrefs.isAlwaysListeningEnabled(context)) }
            var accWatchdog by remember { mutableStateOf(VisionPrefs.isAccessibilityWatchdogEnabled(context)) }
            var neuralPreferred by remember { mutableStateOf(VisionPrefs.isNeuralVoicePreferred(context)) }

            TriggerToggle("Floating orb", orb) {
                orb = it; VisionPrefs.setFloatingOrbEnabled(context, it)
                if (it) com.vision.ai.ui.VisionFloatingOrb.show(context) else com.vision.ai.ui.VisionFloatingOrb.hide()
            }
            TriggerToggle("Tap cursor", cursor) { cursor = it; VisionPrefs.setHoloCursorEnabled(context, it) }
            TriggerToggle("Witty Hinglish persona", ultron) { ultron = it; VisionPrefs.setUltronPersona(context, it) }
            TriggerToggle("Always Listening (Wake Word)", alwaysListening) {
                alwaysListening = it; VisionPrefs.setAlwaysListeningEnabled(context, it)
                if (it) com.vision.ai.voice.VisionVoicePipeline.startAlwaysListening(context)
                else com.vision.ai.voice.VisionVoicePipeline.stopAlwaysListening()
            }
            TriggerToggle("Accessibility Watchdog (Auto Restart Nag)", accWatchdog) {
                accWatchdog = it; VisionPrefs.setAccessibilityWatchdogEnabled(context, it)
            }
            TriggerToggle("HD Neural Voice (Supertonic 3 — slower, 123 MB)", neuralPreferred) {
                neuralPreferred = it; VisionPrefs.setNeuralVoicePreferred(context, it)
            }
            Text("Default: Fast preinstalled System TTS (instant response, no download)", color = palette.textMuted, fontSize = 10.sp)
        }
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun TriggerToggle(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, color = Color(0xFFE2E8F0), fontSize = 12.sp)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}
