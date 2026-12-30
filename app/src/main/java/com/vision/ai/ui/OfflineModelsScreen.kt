package com.vision.ai.ui
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vision.ai.core.HudThemePalette
import com.vision.ai.offline.*
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun OfflineModelsSheet(
    palette: HudThemePalette,
    onClose: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val dlState by ResumableModelDownloader.state.collectAsState()
    val localModels by OfflineLlmManager.localModels.collectAsState()
    val activePath by OfflineLlmManager.activeModelPath.collectAsState()
    val llmStatus by OfflineLlmManager.status.collectAsState()
    val llmBusy by OfflineLlmManager.isBusy.collectAsState()

    var customUrl by remember { mutableStateOf("") }
    var importMsg by remember { mutableStateOf("") }
    var vadReady by remember { mutableStateOf(OfflineSpeechPipeline.isVadReady(ctx)) }
    var baseReady by remember { mutableStateOf(OfflineSpeechPipeline.isWhisperBaseReady(ctx)) }
    var smallReady by remember { mutableStateOf(OfflineSpeechPipeline.isWhisperSmallReady(ctx)) }
    var kokoroReady by remember { mutableStateOf(OfflineSpeechPipeline.isKokoroReady(ctx)) }

    LaunchedEffect(Unit) { OfflineLlmManager.refreshLocalLibrary(ctx) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = OfflineLlmManager.importFromUri(ctx, uri) { importMsg = it }
                if (res.isFailure) importMsg = "Import failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun refreshVoiceBadges() {
        vadReady = OfflineSpeechPipeline.isVadReady(ctx)
        baseReady = OfflineSpeechPipeline.isWhisperBaseReady(ctx)
        smallReady = OfflineSpeechPipeline.isWhisperSmallReady(ctx)
        kokoroReady = OfflineSpeechPipeline.isKokoroReady(ctx)
        OfflineLlmManager.refreshLocalLibrary(ctx)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Transparent)
            .padding(vertical = 4.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("100% On-Device Model Hub • 6GB RAM Optimized", color = palette.textMuted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 4.dp))

        // Active Brain Status
        GlassCard(palette, borderColor = if (activePath != null) Color(0xFF00E676) else palette.primary.copy(0.3f)) {
            SectionHeader("Active Local LLM (ctx=2048 • 4 threads)", palette)
            Text(llmStatus, color = if (activePath != null) Color(0xFF00E676) else palette.textPrimary, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { OfflinePipelineOrchestrator.startHandsFree(ctx); Toast.makeText(ctx, "Offline VAD + Whisper ON", Toast.LENGTH_SHORT).show() },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676))
                ) { Text("START OFFLINE MIC", color = Color.Black, fontSize = 10.5.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = { OfflinePipelineOrchestrator.stopHandsFree() }) {
                    Text("STOP", color = Color(0xFFFF5252), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // Live Resumable Download Progress Card
        if (dlState.activeId != null || dlState.message.isNotBlank()) {
            GlassCard(palette, borderColor = Color(0xFFFFC107)) {
                Text(dlState.label.ifBlank { "Downloader" }, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(
                    "${dlState.message}  •  ${dlState.downloadedMb}/${dlState.totalMb} MB  •  ${String.format(Locale.US, "%.2f", dlState.speedMbps)} MB/s",
                    color = Color(0xFFFDE68A), fontSize = 10.5.sp, fontFamily = FontFamily.Monospace
                )
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(progress = { dlState.progressPct / 100f }, modifier = Modifier.fillMaxWidth(), color = Color(0xFFFFC107))
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dlState.isRunning) {
                        OutlinedButton(onClick = { ResumableModelDownloader.pause() }) { Text("PAUSE", color = Color(0xFFFFC107), fontSize = 10.5.sp) }
                    } else if (dlState.isPaused) {
                        Button(onClick = { ResumableModelDownloader.resume(ctx) { refreshVoiceBadges() } }) { Text("RESUME", fontSize = 10.5.sp) }
                    }
                    OutlinedButton(onClick = { ResumableModelDownloader.cancel() }) { Text("CANCEL", color = Color(0xFFFF5252), fontSize = 10.5.sp) }
                }
            }
        }

        // Offline Voice Stack (Silero VAD + Whisper Base/Small + Kokoro-82M)
        GlassCard(palette) {
            SectionHeader("Offline Voice Stack (Sherpa-ONNX)", palette, "VAD Barge-In • Whisper STT")
            OfflineModelCatalog.VOICE_MODELS.forEach { spec ->
                val ready = when (spec.id) {
                    "silero_vad_v5" -> vadReady
                    "whisper_base_int8" -> baseReady
                    "whisper_small_int8" -> smallReady
                    else -> kokoroReady
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(0.05f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(spec.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text(spec.subtitle, color = palette.textMuted, fontSize = 10.sp)
                    }
                    if (ready) {
                        Text("READY", color = Color(0xFF00E676), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Button(
                            enabled = !dlState.isRunning,
                            onClick = { ResumableModelDownloader.start(ctx, spec) { refreshVoiceBadges() } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("GET", fontSize = 10.5.sp) }
                    }
                }
            }
        }

        // Curated 6GB-RAM GGUF Downloads
        GlassCard(palette) {
            SectionHeader("Download GGUF LLM (Curated 6GB RAM)", palette)
            OfflineModelCatalog.LLM_MODELS.forEach { spec ->
                val exists = localModels.any { it.name.equals(spec.fileName, true) }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(0.05f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(spec.title, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("${spec.subtitle} • ~${spec.approxSizeMb} MB", color = palette.textMuted, fontSize = 10.sp)
                    }
                    if (exists) {
                        Text("SAVED", color = Color(0xFF00E676), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                    } else {
                        Button(
                            enabled = !dlState.isRunning,
                            onClick = { ResumableModelDownloader.start(ctx, spec) { refreshVoiceBadges() } },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) { Text("GET", fontSize = 10.5.sp) }
                    }
                }
            }
        }

        // Custom Hugging Face / Direct .gguf URL Box
        GlassCard(palette) {
            SectionHeader("Custom Hugging Face / Direct .gguf URL", palette)
            OutlinedTextField(
                value = customUrl, onValueChange = { customUrl = it },
                placeholder = { Text("https://huggingface.co/.../model.gguf", fontSize = 11.sp) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White, focusedBorderColor = palette.primary)
            )
            Spacer(Modifier.height(6.dp))
            Button(
                enabled = !dlState.isRunning && customUrl.isNotBlank(),
                onClick = {
                    val norm = OfflineModelCatalog.normalizeDownloadUrl(customUrl)
                    val fileName = norm.substringAfterLast('/').substringBefore('?').ifBlank { "custom_model.gguf" }.let { if (it.endsWith(".gguf", true)) it else "$it.gguf" }
                    ResumableModelDownloader.start(ctx, CuratedModelSpec("custom_$fileName", fileName, "Custom URL", fileName, norm, 1000L, ModelKind.LLM_GGUF)) {
                        customUrl = ""; refreshVoiceBadges()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("DOWNLOAD CUSTOM GGUF", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
        }

        // Local Library & Import from Storage
        GlassCard(palette) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                SectionHeader("Local Library (${localModels.size})", palette, "filesDir/models/llm/")
                OutlinedButton(onClick = { importLauncher.launch(arrayOf("*/*")) }) {
                    Text("IMPORT .GGUF", color = palette.primary, fontSize = 10.sp)
                }
            }
            if (importMsg.isNotBlank()) Text(importMsg, color = Color(0xFFFDE68A), fontSize = 10.5.sp)
            if (localModels.isEmpty()) {
                Text("No .gguf models yet. Download above or import from Storage.", color = palette.textMuted, fontSize = 11.sp)
            } else {
                localModels.forEach { m ->
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(0.05f))
                            .border(1.dp, if (m.isActive) Color(0xFF00E676) else Color.Transparent, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(m.name, color = Color.White, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            Text(if (m.isActive) "ACTIVE • ${m.sizeMb} MB" else "${m.sizeMb} MB", color = if (m.isActive) Color(0xFF00E676) else palette.textMuted, fontSize = 10.sp)
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (m.isActive) {
                                OutlinedButton(enabled = !llmBusy, onClick = { scope.launch { OfflineLlmManager.unload(ctx) } }) {
                                    Text("UNLOAD", color = Color(0xFFFFC107), fontSize = 10.sp)
                                }
                            } else {
                                Button(enabled = !llmBusy, onClick = { scope.launch { OfflineLlmManager.loadModel(ctx, m.file) } }) {
                                    Text("LOAD", fontSize = 10.sp)
                                }
                            }
                            OutlinedButton(enabled = !llmBusy, onClick = { scope.launch { OfflineLlmManager.deleteModel(ctx, m.file) } }) {
                                Text("DELETE", color = Color(0xFFFF5252), fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}