package com.vision.ai.offline
import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class DownloadUiState(
    val activeId: String? = null,
    val label: String = "",
    val progressPct: Int = 0,
    val downloadedMb: Long = 0L,
    val totalMb: Long = 0L,
    val speedMbps: Double = 0.0,
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val message: String = ""
)

object ResumableModelDownloader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.MINUTES)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val _state = MutableStateFlow(DownloadUiState())
    val state: StateFlow<DownloadUiState> = _state.asStateFlow()

    private var activeJob: Job? = null
    private val pauseFlag = AtomicBoolean(false)
    private val cancelFlag = AtomicBoolean(false)
    private var lastSpec: CuratedModelSpec? = null

    fun start(ctx: Context, spec: CuratedModelSpec, onComplete: () -> Unit = {}) {
        val appCtx = ctx.applicationContext
        if (_state.value.isRunning) return
        lastSpec = spec
        pauseFlag.set(false)
        cancelFlag.set(false)
        val normalizedUrl = OfflineModelCatalog.normalizeDownloadUrl(spec.url)
        val finalTarget = resolveTargetFile(appCtx, spec)
        val partFile = File(finalTarget.parentFile, "${spec.fileName}.part")

        activeJob = scope.launch {
            try {
                finalTarget.parentFile?.mkdirs()
                val existing = if (partFile.exists()) partFile.length() else 0L
                val rb = Request.Builder().url(normalizedUrl)
                if (existing > 0L) rb.addHeader("Range", "bytes=$existing-")
                _state.value = DownloadUiState(spec.id, spec.title, 0, existing / (1024*1024), spec.approxSizeMb, isRunning = true, message = "Connecting...")

                client.newCall(rb.build()).execute().use { resp ->
                    if (!resp.isSuccessful && resp.code != 206) {
                        throw IllegalStateException("HTTP ${resp.code}")
                    }
                    val contentType = resp.header("Content-Type").orEmpty()
                    if (contentType.contains("text/html", true)) {
                        throw IllegalStateException("URL returned HTML page (use direct /resolve/main/ link)")
                    }
                    val resumed = (resp.code == 206)
                    val startBytes = if (resumed) existing else 0L
                    val body = resp.body ?: throw IllegalStateException("Empty response")
                    val contentLen = body.contentLength()
                    val totalBytes = if (contentLen > 0) startBytes + contentLen else spec.approxSizeMb * 1024L * 1024L

                    var done = startBytes
                    var lastReportMs = System.currentTimeMillis()
                    var bytesSinceReport = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(partFile, resumed).use { output ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                if (pauseFlag.get()) {
                                    _state.value = _state.value.copy(isRunning = false, isPaused = true, speedMbps = 0.0, message = "Paused (${done/(1024*1024)} MB saved)")
                                    return@launch
                                }
                                if (cancelFlag.get()) {
                                    partFile.delete()
                                    _state.value = DownloadUiState(message = "Download cancelled.")
                                    return@launch
                                }
                                val n = input.read(buf)
                                if (n == -1) break
                                output.write(buf, 0, n)
                                done += n
                                bytesSinceReport += n

                                val now = System.currentTimeMillis()
                                val dt = now - lastReportMs
                                if (dt >= 350L) {
                                    val speed = (bytesSinceReport / 1048576.0) / (dt / 1000.0)
                                    val pct = ((done * 100L) / totalBytes.coerceAtLeast(1L)).toInt().coerceIn(0, 99)
                                    _state.value = DownloadUiState(
                                        activeId = spec.id, label = spec.title, progressPct = pct,
                                        downloadedMb = done / (1024 * 1024), totalMb = totalBytes / (1024 * 1024),
                                        speedMbps = speed, isRunning = true, message = "Downloading..."
                                    )
                                    lastReportMs = now
                                    bytesSinceReport = 0L
                                }
                            }
                        }
                    }

                    // Basic size check to catch truncated or corrupted files
                    val minExpected = if (spec.kind == ModelKind.VAD_ONNX) 100_000L else 10_000_000L
                    if (partFile.length() < minExpected) {
                        partFile.delete()
                        throw IllegalStateException("File too small / corrupted.")
                    }

                    if (spec.kind == ModelKind.STT_ARCHIVE || spec.kind == ModelKind.TTS_ARCHIVE) {
                        _state.value = _state.value.copy(progressPct = 95, speedMbps = 0.0, message = "Extracting archive...")
                        val extractDir = resolveExtractDir(appCtx, spec)
                        extractTarBz2(partFile, extractDir)
                        partFile.delete()
                    } else {
                        if (finalTarget.exists()) finalTarget.delete()
                        if (!partFile.renameTo(finalTarget)) {
                            partFile.copyTo(finalTarget, overwrite = true)
                            partFile.delete()
                        }
                    }

                    _state.value = DownloadUiState(
                        activeId = spec.id, label = spec.title, progressPct = 100,
                        downloadedMb = done / (1024 * 1024), totalMb = totalBytes / (1024 * 1024),
                        isRunning = false, message = "Installed: ${spec.title}"
                    )
                    withContext(Dispatchers.Main) { onComplete() }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.value = _state.value.copy(isRunning = false, isPaused = true, speedMbps = 0.0, message = "Error: ${e.message}")
            }
        }
    }

    fun pause() { pauseFlag.set(true) }
    fun resume(ctx: Context, onComplete: () -> Unit = {}) { lastSpec?.let { start(ctx, it, onComplete) } }
    fun cancel() { cancelFlag.set(true); activeJob?.cancel() }

    private fun resolveTargetFile(ctx: Context, spec: CuratedModelSpec): File = when (spec.kind) {
        ModelKind.LLM_GGUF -> File(OfflinePaths.llmDir(ctx), spec.fileName)
        ModelKind.VAD_ONNX -> OfflinePaths.vadFile(ctx)
        ModelKind.STT_ARCHIVE -> File(OfflinePaths.modelsRoot(ctx), "stt/${spec.fileName}")
        ModelKind.TTS_ARCHIVE -> File(OfflinePaths.modelsRoot(ctx), "tts/${spec.fileName}")
    }

    private fun resolveExtractDir(ctx: Context, spec: CuratedModelSpec): File = when (spec.id) {
        "whisper_base_int8" -> OfflinePaths.sttBaseDir(ctx)
        "whisper_small_int8" -> OfflinePaths.sttSmallDir(ctx)
        else -> if (':' in spec.id) File(OfflinePaths.modelsRoot(ctx), spec.id.replace(':', '/'))
        else OfflinePaths.ttsKokoroDir(ctx)
    }

    private fun extractTarBz2(archive: File, dest: File) {
        if (dest.exists()) dest.deleteRecursively()
        dest.mkdirs()
        val canon = dest.canonicalPath + File.separator
        FileInputStream(archive).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        val buf = ByteArray(64 * 1024)
                        while (true) {
                            val entry = tis.nextEntry ?: break
                            val out = File(dest, entry.name)
                            if (!out.canonicalPath.startsWith(canon)) continue
                            if (entry.isDirectory) out.mkdirs()
                            else {
                                out.parentFile?.mkdirs()
                                FileOutputStream(out).use { fos ->
                                    while (true) {
                                        val r = tis.read(buf)
                                        if (r == -1) break
                                        fos.write(buf, 0, r)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}