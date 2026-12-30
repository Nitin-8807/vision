package com.vision.ai.offline
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.nehuatl.llamacpp.LlamaHelper
import java.io.File
import java.io.FileOutputStream

/**
 * Universal Offline Brain via llama.cpp (llamacpp-kotlin).
 * - Auto-scans filesDir/models/llm/ for ANY .gguf file
 * - Strictly releases previous context before loading a new model (6GB RAM safe!)
 * - Streams tokens & emits complete sentences directly to Kokoro TTS
 */
object OfflineLlmManager {
    private const val TAG = "OfflineLlmManager"
    const val CONTEXT_SIZE = 2048
    const val N_THREADS = 4 // Documented target profile for Snapdragon 662 / mid-range CPUs

    private val _localModels = MutableStateFlow<List<LocalGgufModel>>(emptyList())
    val localModels: StateFlow<List<LocalGgufModel>> = _localModels.asStateFlow()

    private val _activeModelPath = MutableStateFlow<String?>(null)
    val activeModelPath: StateFlow<String?> = _activeModelPath.asStateFlow()

    private val _status = MutableStateFlow("No offline LLM loaded")
    val status: StateFlow<String> = _status.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    // Without a handler, a native-library Error inside the loader coroutine kills the app.
    private fun newScope() = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, t ->
            Log.e(TAG, "llama.cpp failed", t)
            _status.value = "Load failed: ${t.javaClass.simpleName}: ${t.message}"
            _isBusy.value = false
        })
    private var llmScope = newScope()
    private var llmEvents = MutableSharedFlow<LlamaHelper.LLMEvent>(
        extraBufferCapacity = 128,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private var helper: LlamaHelper? = null
    private var genJob: Job? = null
    private val history = ArrayDeque<Pair<String, String>>() // last 8 turns

    fun refreshLocalLibrary(ctx: Context) {
        val dir = OfflinePaths.llmDir(ctx)
        val active = _activeModelPath.value
        val list = dir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".gguf", ignoreCase = true) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { f ->
                LocalGgufModel(
                    file = f,
                    name = f.name,
                    sizeMb = f.length() / (1024L * 1024L),
                    isActive = f.absolutePath == active
                )
            } ?: emptyList()
        _localModels.value = list
        ctx.getSharedPreferences("vision_llm", Context.MODE_PRIVATE).getString("loading", null)?.let {
            if (!_isBusy.value) _status.value = "Pichhli baar $it load karte waqt app band ho gaya tha"
        }
    }

    /** Safely unloads previous llama.cpp native context & frees RAM before loading another. */
    suspend fun unload(ctx: Context? = null) = withContext(Dispatchers.IO) {
        stopGeneration()
        val old = helper
        helper = null
        _activeModelPath.value = null
        if (old != null) {
            // Invoke native release/abort reflectively so it works cleanly across 0.4.x–0.5.x
            for (methodName in listOf("abort", "stopPrediction", "release")) {
                try { old.javaClass.getMethod(methodName).invoke(old) } catch (_: Throwable) {}
            }
        }
        try { llmScope.cancel() } catch (_: Exception) {}
        llmScope = newScope()
        llmEvents = MutableSharedFlow(extraBufferCapacity = 128, onBufferOverflow = BufferOverflow.DROP_OLDEST)
        System.gc()
        _status.value = "Model unloaded (RAM freed)"
        ctx?.let { refreshLocalLibrary(it) }
    }

    suspend fun loadModel(ctx: Context, file: File): Boolean = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.name.endsWith(".gguf", true)) {
            _status.value = "Invalid .gguf file"
            return@withContext false
        }
        val magic = ByteArray(4)
        val isGguf = runCatching { file.inputStream().use { it.read(magic) == 4 && String(magic) == "GGUF" } }.getOrDefault(false)
        if (!isGguf) {
            _status.value = "Ye GGUF model nahi hai, ya file adhoori hai"
            return@withContext false
        }
        val mem = android.app.ActivityManager.MemoryInfo()
        ctx.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(mem)
        if (file.length() > mem.availMem * 8 / 10) {
            _status.value = "RAM kam hai: model ${file.length() / 1048576} MB, free ${mem.availMem / 1048576} MB. Chhota model lo."
            return@withContext false
        }
        // CRITICAL 6GB RAM SAFETY: free old model completely before loading new one!
        _isBusy.value = true
        _status.value = "Releasing old model..."
        unload(ctx)

        _status.value = "Loading ${file.name} (ctx=$CONTEXT_SIZE)..."
        val loadedDef = CompletableDeferred<Boolean>()
        val mark = ctx.getSharedPreferences("vision_llm", Context.MODE_PRIVATE)
        mark.edit().putString("loading", file.name).commit()
        val h: LlamaHelper = try {
            LlamaHelper(ctx.applicationContext.contentResolver, llmScope, llmEvents)
        } catch (t: Throwable) {
            Log.e(TAG, "LlamaHelper constructor crashed", t)
            helper = null
            _activeModelPath.value = null
            _status.value = "Error: LLM native init failed"
            refreshLocalLibrary(ctx)
            return@withContext false
        }
        helper = h

        try {
            val errWatch = llmScope.launch {
    llmEvents.collect { ev ->
        if (ev is LlamaHelper.LLMEvent.Error) {
            _status.value = "Load failed"
            loadedDef.complete(false)
        }
    }
}
h.load(
    path = Uri.fromFile(file).toString(),
    contextLength = CONTEXT_SIZE,
    useMmap = true,
    failed = { why -> _status.value = "Load failed: $why"; loadedDef.complete(false) },
    loaded = { _ -> errWatch.cancel(); loadedDef.complete(true) }
)
            val ok = withTimeoutOrNull(60_000L) { loadedDef.await() } == true
            if (ok) {
                _activeModelPath.value = file.absolutePath
                _status.value = "ACTIVE: ${file.name}"
            } else {
                helper = null
                _activeModelPath.value = null
                if (!_status.value.startsWith("Load failed")) _status.value = "Load timed out"
            }
            refreshLocalLibrary(ctx)
            ok
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Log.e(TAG, "Exception loading GGUF", t)
            helper = null
            _activeModelPath.value = null
            _status.value = "Error: ${t.message}"
            refreshLocalLibrary(ctx)
            false
        } finally {
            mark.edit().remove("loading").apply()
            _isBusy.value = false
        }
    }

    suspend fun deleteModel(ctx: Context, file: File): Boolean = withContext(Dispatchers.IO) {
        if (_activeModelPath.value == file.absolutePath) unload(ctx)
        val ok = file.delete()
        refreshLocalLibrary(ctx)
        ok
    }

    /** Generate with crash protection — native llama.cpp errors are caught and returned as empty string. */
    suspend fun generateStreamingSafe(
        userText: String,
        systemPrompt: String,
        onToken: (String) -> Unit,
        onSentence: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        return try {
            generateStreaming(userText, systemPrompt, onToken, onSentence)
        } catch (e: Exception) {
            Log.e(TAG, "generateStreaming crashed", e)
            _status.value = "Offline LLM error: ${e.message.take(100)}"
            ""
        }
    }

    /** Imports a user-selected .gguf file from Storage (OpenDocument) into filesDir/models/llm/. */
    suspend fun importFromUri(ctx: Context, uri: Uri, onProgress: (String) -> Unit): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                var displayName = "imported_${System.currentTimeMillis()}.gguf"
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                }
                if (!displayName.endsWith(".gguf", true)) displayName += ".gguf"
                val dest = File(OfflinePaths.llmDir(ctx), displayName)
                onProgress("Importing $displayName...")
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(dest).use { output ->
                        val buf = ByteArray(128 * 1024)
                        var total = 0L
                        var lastReport = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n == -1) break
                            output.write(buf, 0, n)
                            total += n
                            val now = System.currentTimeMillis()
                            if (now - lastReport > 600L) {
                                onProgress("Importing: ${total / (1024 * 1024)} MB")
                                lastReport = now
                            }
                        }
                    }
                } ?: return@withContext Result.failure(IllegalStateException("Cannot open selected file"))
                refreshLocalLibrary(ctx)
                onProgress("Imported: $displayName")
                Result.success(dest)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    fun stopGeneration() {
        genJob?.cancel()
        genJob = null
        helper?.let { h ->
            for (m in listOf("abort", "stopPrediction")) {
                try { h.javaClass.getMethod(m).invoke(h) } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Streams tokens from llama.cpp and emits completed sentences to Kokoro TTS in real time!
     */
    suspend fun generateStreaming(
        userText: String,
        systemPrompt: String,
        onToken: (String) -> Unit,
        onSentence: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val h = helper ?: return@withContext ""
        val modelName = _activeModelPath.value?.substringAfterLast('/')?.lowercase().orEmpty()
        val prompt = buildPrompt(modelName, systemPrompt, userText)
        val full = StringBuilder()
        val sentenceBuf = StringBuilder()
        val done = CompletableDeferred<String>()

        val collector = llmScope.launch {
            llmEvents.collect { ev ->
                when (ev) {
                    is LlamaHelper.LLMEvent.Ongoing -> {
                        val tok = ev.word
                        full.append(tok)
                        sentenceBuf.append(tok)
                        onToken(tok)
                        // Stream each completed sentence straight to Kokoro TTS!
                        val s = sentenceBuf.toString()
                        if (sentenceBuf.length >= 18 && s.lastOrNull() in setOf('.', '?', '!', '\n', '।')) {
                            val clean = cleanStopTokens(s)
                            if (clean.isNotBlank()) onSentence(clean)
                            sentenceBuf.clear()
                        }
                        if (full.length > 520) done.complete(cleanStopTokens(full.toString()))
                    }
                    is LlamaHelper.LLMEvent.Done -> done.complete(cleanStopTokens(full.toString()))
                    is LlamaHelper.LLMEvent.Error -> done.complete(cleanStopTokens(full.toString()))
                    else -> Unit
                }
            }
        }

        genJob = collector
        try {
            h.predict(prompt)  // native call — can throw on model unload / memory pressure
            val result = withTimeoutOrNull(35_000L) { done.await() } ?: cleanStopTokens(full.toString())
            val tail = cleanStopTokens(sentenceBuf.toString())
            if (tail.isNotBlank()) onSentence(tail)
            if (result.isNotBlank()) {
                history.addLast(userText to result)
                while (history.size > 8) history.removeFirst()
            }
            result
        } catch (e: Exception) {
            Log.e(TAG, "predict/await crashed", e)
            _status.value = "LLM generation error: ${e.message.take(100)}"
            cleanStopTokens(full.toString())
        } finally {
            collector.cancel()
            genJob = null
        }
    }

    private fun cleanStopTokens(s: String): String = s
        .replace("<|eot_id|>", "")
        .replace("<|im_end|>", "")
        .replace("<end_of_turn>", "")
        .replace("</s>", "")
        .trim()

    private fun buildPrompt(modelName: String, sys: String, user: String): String = buildString {
        when {
            modelName.contains("llama") -> {
                append("<|begin_of_text|><|start_header_id|>system<|end_header_id|>\n\n$sys<|eot_id|>")
                for ((u, a) in history) {
                    append("<|start_header_id|>user<|end_header_id|>\n\n$u<|eot_id|>")
                    append("<|start_header_id|>assistant<|end_header_id|>\n\n$a<|eot_id|>")
                }
                append("<|start_header_id|>user<|end_header_id|>\n\n$user<|eot_id|><|start_header_id|>assistant<|end_header_id|>\n\n")
            }
            modelName.contains("gemma") -> {
                append("<start_of_turn>user\n$sys\n\n$user<end_of_turn>\n<start_of_turn>model\n")
            }
            else -> {
                // Default Qwen2.5 ChatML
                append("<|im_start|>system\n$sys<|im_end|>\n")
                for ((u, a) in history) {
                    append("<|im_start|>user\n$u<|im_end|>\n<|im_start|>assistant\n$a<|im_end|>\n")
                }
                append("<|im_start|>user\n$user<|im_end|>\n<|im_start|>assistant\n")
            }
        }
    }
}