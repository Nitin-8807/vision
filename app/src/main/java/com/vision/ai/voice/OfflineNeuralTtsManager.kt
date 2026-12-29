package com.vision.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import kotlinx.coroutines.Dispatchers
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
import kotlin.math.sqrt

data class NeuralVoicePreset(val sid: Int, val label: String)

/**
 * 100% offline 24 kHz hyper-realistic neural voice engine powered by
 * Sherpa-ONNX v2.0.4 + Supertonic 3 INT8 (31 languages incl. Hindi & English).
 */
object OfflineNeuralTtsManager {
    private const val TAG = "OfflineNeuralTTS"
    const val MODEL_FOLDER_NAME = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    const val MODEL_DOWNLOAD_URL =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2"
    const val MODEL_APPROX_SIZE_MB = 123

    private val REQUIRED_FILES = listOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin"
    )

    val VOICES: List<NeuralVoicePreset> = listOf(
        NeuralVoicePreset(0, "F1 • Female (Warm)"),
        NeuralVoicePreset(1, "F2 • Female (Soft)"),
        NeuralVoicePreset(2, "F3 • Female (Clear)"),
        NeuralVoicePreset(3, "F4 • Female (Calm)"),
        NeuralVoicePreset(4, "F5 • Female (Dynamic)"),
        NeuralVoicePreset(5, "M1 • Male (Crisp)"),
        NeuralVoicePreset(6, "M2 • Male (Deep JARVIS)"),
        NeuralVoicePreset(7, "M3 • Male (Studio)"),
        NeuralVoicePreset(8, "M4 • Male (Narrator)"),
        NeuralVoicePreset(9, "M5 • Male (Smooth)")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.MINUTES)
        .followRedirects(true)
        .build()

    @Volatile private var tts: OfflineTts? = null
    @Volatile private var loadedPath: String? = null
    @Volatile private var activeTrack: AudioTrack? = null
    private val loadLock = Any()
    private val synthLock = Any()
    private val stopFlag = AtomicBoolean(false)
    private val cancelDownloadFlag = AtomicBoolean(false)

    @Volatile var isDownloading: Boolean = false
        private set
    @Volatile var isSpeaking: Boolean = false
        private set

    fun getModelDir(context: Context): File =
        File(File(context.filesDir, "neural_tts"), MODEL_FOLDER_NAME)

    fun isModelReady(context: Context): Boolean {
        val dir = getModelDir(context)
        return dir.exists() && REQUIRED_FILES.all { File(dir, it).let { f -> f.exists() && f.length() > 100L } }
    }

    fun getInstalledSizeMb(context: Context): Long {
        val dir = getModelDir(context)
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() } / (1024L * 1024L)
    }

    fun cancelDownload() {
        cancelDownloadFlag.set(true)
    }

    suspend fun downloadAndInstall(
        context: Context,
        onProgress: (percent: Int, message: String) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        if (isDownloading) return@withContext Result.failure(IllegalStateException("Download already running"))
        isDownloading = true
        cancelDownloadFlag.set(false)

        val root = File(context.filesDir, "neural_tts").apply { mkdirs() }
        val archive = File(root, "supertonic3.tar.bz2.tmp")
        val staging = File(root, "staging_s3")
        val target = getModelDir(context)

        try {
            release()
            staging.deleteRecursively()
            staging.mkdirs()
            onProgress(0, "Connecting to model release...")

            client.newCall(Request.Builder().url(MODEL_DOWNLOAD_URL).build()).execute().use { resp ->
                if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                val body = resp.body ?: throw IllegalStateException("Empty body")
                val total = body.contentLength()
                var done = 0L
                var lastPct = -1
                body.byteStream().use { input ->
                    FileOutputStream(archive).use { output ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            if (cancelDownloadFlag.get()) throw InterruptedException("Cancelled")
                            val n = input.read(buf)
                            if (n == -1) break
                            output.write(buf, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = ((done * 82L) / total).toInt().coerceIn(0, 82)
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(pct, "Downloading ${done / (1024 * 1024)} / ${total / (1024 * 1024)} MB")
                                }
                            }
                        }
                    }
                }
            }

            onProgress(86, "Extracting offline neural voice...")
            extractTarBz2(archive, staging) { if (cancelDownloadFlag.get()) throw InterruptedException("Cancelled") }

            val candidate = File(staging, MODEL_FOLDER_NAME).let { if (it.exists()) it else staging }
            val missing = REQUIRED_FILES.filter { !File(candidate, it).exists() }
            if (missing.isNotEmpty()) throw IllegalStateException("Missing files: ${missing.joinToString()}")

            if (target.exists()) target.deleteRecursively()
            if (!candidate.renameTo(target)) candidate.copyRecursively(target, overwrite = true)

            archive.delete()
            staging.deleteRecursively()
            onProgress(96, "Warming up ONNX Runtime...")
            ensureLoaded(context)
            onProgress(100, "Offline Neural Voice Ready (24 kHz)")
            Result.success(target)
        } catch (e: Exception) {
            Log.e(TAG, "Install error", e)
            archive.delete()
            staging.deleteRecursively()
            Result.failure(e)
        } finally {
            isDownloading = false
        }
    }

    private fun extractTarBz2(archive: File, dest: File, checkCancel: () -> Unit) {
        val destCanonical = dest.canonicalPath
        FileInputStream(archive).use { fis ->
            BufferedInputStream(fis, 64 * 1024).use { bis ->
                BZip2CompressorInputStream(bis, true).use { bzis ->
                    TarArchiveInputStream(bzis).use { tis ->
                        val buf = ByteArray(32 * 1024)
                        while (true) {
                            checkCancel()
                            val entry = tis.nextEntry ?: break
                            val out = File(dest, entry.name)
                            if (!out.canonicalPath.startsWith(destCanonical + File.separator) &&
                                out.canonicalPath != destCanonical
                            ) continue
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

    fun deleteModel(context: Context): Boolean {
        stop()
        release()
        return getModelDir(context).deleteRecursively()
    }

    fun ensureLoaded(context: Context): OfflineTts? {
        if (!isModelReady(context)) return null
        val path = getModelDir(context).absolutePath
        synchronized(loadLock) {
            if (tts != null && loadedPath == path) return tts
            releaseLocked()
            return try {
                val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val cfg = OfflineTtsConfig(
                    model = OfflineTtsModelConfig(
                        supertonic = OfflineTtsSupertonicModelConfig(
                            durationPredictor = "$path/duration_predictor.int8.onnx",
                            textEncoder = "$path/text_encoder.int8.onnx",
                            vectorEstimator = "$path/vector_estimator.int8.onnx",
                            vocoder = "$path/vocoder.int8.onnx",
                            ttsJson = "$path/tts.json",
                            unicodeIndexer = "$path/unicode_indexer.bin",
                            voiceStyle = "$path/voice.bin"
                        ),
                        numThreads = threads,
                        debug = false,
                        provider = "cpu"
                    ),
                    maxNumSentences = 1,
                    silenceScale = 0.18f
                )
                val created = OfflineTts(assetManager = null, config = cfg)
                tts = created
                loadedPath = path
                created
            } catch (t: Throwable) {
                Log.e(TAG, "Init error", t)
                null
            }
        }
    }

    fun cleanText(raw: String): String = raw
        .replace(Regex("https?://\\S+"), "link")
        .replace(Regex("```[\\s\\S]*?```"), "")
        .replace(Regex("[*_`#~|]+"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()

    fun detectLang(text: String, mode: String): String = when (mode) {
        "hi" -> "hi"
        "en" -> "en"
        else -> if (text.any { it in '\u0900'..'\u097F' }) "hi" else "en"
    }

    fun speakBlocking(
        context: Context,
        rawText: String,
        sid: Int,
        speed: Float,
        steps: Int,
        langMode: String,
        onStarted: () -> Unit,
        onAmplitude: (Float) -> Unit,
        onFinished: () -> Unit
    ): Boolean {
        val text = cleanText(rawText)
        if (text.isBlank()) {
            onFinished()
            return true
        }
        val engine = ensureLoaded(context) ?: return false
        stopFlag.set(false)
        val sr = engine.sampleRate().let { if (it > 0) it else 24000 }
        val lang = detectLang(text, langMode)
        var track: AudioTrack? = null
        var notifyDone = false

        synchronized(synthLock) {
            if (stopFlag.get()) {
                onFinished()
                return true
            }
            try {
                val minBuf = AudioTrack.getMinBufferSize(
                    sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(sr / 2)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(sr)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(minBuf * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()

                activeTrack = track
                track?.play()
                isSpeaking = true
                onStarted()

                val genConfig = GenerationConfig(
                    silenceScale = 0.18f,
                    speed = speed.coerceIn(0.6f, 1.8f),
                    sid = sid.coerceIn(0, (engine.numSpeakers() - 1).coerceAtLeast(0)),
                    numSteps = steps.coerceIn(4, 14),
                    extra = mapOf("lang" to lang)
                )

                var streamed = false
                val audio = engine.generateWithConfigAndCallback(text, genConfig) { chunk ->
                    if (stopFlag.get()) 0
                    else {
                        if (chunk.isNotEmpty()) {
                            streamed = true
                            writeSamples(track, chunk, onAmplitude)
                        }
                        1
                    }
                }
                if (!streamed && !stopFlag.get() && audio.samples.isNotEmpty()) {
                    writeSamples(track, audio.samples, onAmplitude)
                }
                if (!stopFlag.get()) {
                    try {
                        track?.flush()
                        Thread.sleep(100)
                    } catch (_: InterruptedException) {}
                }
                notifyDone = true
                return true
            } catch (t: Throwable) {
                Log.e(TAG, "Synth error", t)
                notifyDone = stopFlag.get()
                return stopFlag.get()
            } finally {
                isSpeaking = false
                onAmplitude(0f)
                try {
                    track?.let {
                        if (it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                            it.pause()
                            it.flush()
                            it.stop()
                        }
                        it.release()
                    }
                } catch (_: Exception) {}
                if (activeTrack === track) activeTrack = null
                if (notifyDone) onFinished()
            }
        }
    }

    private fun writeSamples(track: AudioTrack?, samples: FloatArray, onAmplitude: (Float) -> Unit) {
        if (track == null) return
        val pcm = ShortArray(minOf(2048, samples.size))
        var offset = 0
        while (offset < samples.size && !stopFlag.get()) {
            val count = minOf(pcm.size, samples.size - offset)
            var sumSq = 0.0
            for (i in 0 until count) {
                val s = samples[offset + i].coerceIn(-1f, 1f)
                sumSq += (s * s).toDouble()
                pcm[i] = (s * 32767f).toInt().toShort()
            }
            val rms = sqrt(sumSq / count).toFloat()
            onAmplitude((rms * 4.2f).coerceIn(0f, 1f))
            if (track.write(pcm, 0, count) < 0) break
            offset += count
        }
    }

    fun stop() {
        stopFlag.set(true)
        isSpeaking = false
        try {
            activeTrack?.let {
                it.pause()
                it.flush()
                it.stop()
            }
        } catch (_: Exception) {}
    }

    fun release() {
        synchronized(loadLock) { releaseLocked() }
    }

    private fun releaseLocked() {
        try { tts?.free() } catch (_: Exception) {}
        tts = null
        loadedPath = null
    }
}
