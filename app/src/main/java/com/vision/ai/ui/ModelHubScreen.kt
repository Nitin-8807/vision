package com.vision.ai.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vision.ai.core.HudThemePalette
import com.vision.ai.models.*
import com.vision.ai.offline.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Line(title: String, sub: String, palette: HudThemePalette, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.textPrimary, fontSize = 12.sp)
            Text(sub, color = palette.textMuted, fontSize = 10.sp)
        }
        TextButton(onClick = onClick) { Text(action, color = palette.primary, fontSize = 11.sp) }
    }
}

@Composable
fun DownloadsScreen(palette: HudThemePalette) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    val items = remember(version) { ModelHub.installed(ctx) }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        GlassCard(palette) {
            SectionHeader("Downloaded (${items.sumOf { it.sizeMb }} MB)", palette)
            if (items.isEmpty()) Text("Abhi kuch download nahi hua.", color = palette.textMuted)
            items.forEach { m ->
                val key = if (m.kind == "tts") "tts_dir" else if (m.kind == "stt") "stt_dir" else ""
                val active = key.isNotEmpty() && ModelHub.selected(ctx, key) == m.file.path
                Line(m.file.name, "${m.kind} • ${m.sizeMb} MB${if (active) " • IN USE" else ""}", palette, "DELETE") {
                    m.file.deleteRecursively()
                    if (active) ModelHub.select(ctx, key, "")
                    version++
                }
                if (key.isNotEmpty() && !active) TextButton(onClick = { ModelHub.select(ctx, key, m.file.path); version++ }) { Text("USE THIS", fontSize = 11.sp) }
                if (m.kind == "llm") TextButton(onClick = { scope.launch { OfflineLlmManager.loadModel(ctx, m.file) } }) { Text("LOAD", fontSize = 11.sp) }
            }
            val status by OfflineLlmManager.status.collectAsState()
            Text(status, color = palette.textMuted, fontSize = 11.sp)
        }
    }
}

@Composable
fun BrowseScreen(palette: HudThemePalette) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val dl by ResumableModelDownloader.state.collectAsState()
    var kind by remember { mutableStateOf("LLM") }
    var query by remember { mutableStateOf("") }
    var repos by remember { mutableStateOf(listOf<String>()) }
    var files by remember { mutableStateOf(listOf<CuratedModelSpec>()) }
    var msg by remember { mutableStateOf("") }
    fun <T> fetch(block: () -> T, done: (T) -> Unit) {
        msg = "Loading..."
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { block() } }
                .onSuccess { done(it); msg = "" }
                .onFailure { msg = "List nahi aayi: ${it.message}" }
        }
    }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row {
            listOf("LLM", "STT", "TTS").forEach { k ->
                CyberChip(k, palette, selected = kind == k) { kind = k; repos = emptyList(); files = emptyList(); msg = "" }
            }
        }
        OutlinedTextField(query, { query = it }, label = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Button(onClick = {
            if (kind == "LLM") fetch({ ModelHub.llmRepos(query) }) { repos = it; files = emptyList() }
            else fetch({ ModelHub.voiceModels(kind == "TTS") }) { list -> files = list.filter { it.title.contains(query, true) } }
        }) { Text("FETCH ONLINE LIST") }
        if (dl.activeId != null) Text("${dl.label}: ${dl.progressPct}% ${dl.message}", color = palette.primary, fontSize = 11.sp)
        if (msg.isNotEmpty()) Text(msg, color = palette.textMuted)
        files.forEach { f ->
            Line(f.title, "${f.approxSizeMb} MB", palette, "GET") {
                if (!dl.isRunning) ResumableModelDownloader.start(ctx, f) {}
            }
        }
        if (files.isEmpty()) repos.forEach { r ->
            Line(r, "Hugging Face", palette, "FILES") { fetch({ ModelHub.llmFiles(r) }) { files = it } }
        }
    }
}
