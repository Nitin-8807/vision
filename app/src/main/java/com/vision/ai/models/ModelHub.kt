package com.vision.ai.models

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.*
import com.vision.ai.offline.CuratedModelSpec
import com.vision.ai.offline.ModelKind
import com.vision.ai.offline.OfflinePaths
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class Installed(val kind: String, val file: File, val sizeMb: Long)

object ModelHub {
    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.setRequestProperty("User-Agent", "VISION")
        try {
            check(c.responseCode == 200) { "HTTP ${c.responseCode}" }
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    /** Hugging Face repos with GGUF files. Call off the main thread. */
    fun llmRepos(query: String): List<String> {
        val q = URLEncoder.encode(query.ifBlank { "instruct" }, "UTF-8")
        val a = JSONArray(get("https://huggingface.co/api/models?filter=gguf&search=$q&sort=downloads&direction=-1&limit=40"))
        return (0 until a.length()).map { a.getJSONObject(it).getString("id") }
    }

    fun llmFiles(repo: String): List<CuratedModelSpec> {
        val a = JSONArray(get("https://huggingface.co/api/models/$repo/tree/main"))
        return (0 until a.length()).map { a.getJSONObject(it) }
            .filter { it.getString("path").endsWith(".gguf") && !it.getString("path").contains("mmproj") && !it.getString("path").contains("-of-") }
            .map {
                val name = it.getString("path")
                CuratedModelSpec("llm:$name", name, repo, name, "https://huggingface.co/$repo/resolve/main/$name", it.optLong("size") / 1048576, ModelKind.LLM_GGUF)
            }
    }

    /** Only the families the app can actually run: Whisper for STT, Piper and Kokoro for TTS. */
    fun voiceModels(tts: Boolean): List<CuratedModelSpec> {
        val tag = if (tts) "tts-models" else "asr-models"
        val a = JSONObject(get("https://api.github.com/repos/k2-fsa/sherpa-onnx/releases/tags/$tag")).getJSONArray("assets")
        return (0 until a.length()).map { a.getJSONObject(it) }.mapNotNull {
            val name = it.getString("name")
            val ok = name.endsWith(".tar.bz2") &&
                if (tts) name.startsWith("vits-piper-") || name.startsWith("kokoro-") else name.startsWith("sherpa-onnx-whisper-")
            if (!ok) null else {
                val id = name.removeSuffix(".tar.bz2")
                CuratedModelSpec((if (tts) "tts:" else "stt:") + id, id, tag, name, it.getString("browser_download_url"),
                    it.optLong("size") / 1048576, if (tts) ModelKind.TTS_ARCHIVE else ModelKind.STT_ARCHIVE)
            }
        }
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vision_models", Context.MODE_PRIVATE)
    fun selected(c: Context, key: String): String = prefs(c).getString(key, "") ?: ""
    fun select(c: Context, key: String, value: String) = prefs(c).edit().putString(key, value).apply()
    private fun size(f: File) = f.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1048576

    fun installed(c: Context): List<Installed> {
        val root = OfflinePaths.modelsRoot(c)
        fun list(sub: String) = File(root, sub).listFiles().orEmpty()
            .filter { if (it.isDirectory) size(it) > 0 else it.name.endsWith(".gguf") }
            .map { Installed(sub, it, size(it)) }
        val supertonic = c.filesDir.walkTopDown().maxDepth(3).firstOrNull { it.isDirectory && it.name.startsWith("sherpa-onnx-supertonic") }
        val extra = listOfNotNull(supertonic?.let { Installed("supertonic", it, size(it)) })
        return (list("llm") + list("stt") + list("tts") + list("vad") + extra).distinctBy { it.file.absolutePath }
    }
}

/** Speaks with a downloaded Kokoro or Piper voice. */
object DownloadedVoice {
    private var tts: OfflineTts? = null
    private var loaded = ""
    @Volatile private var track: AudioTrack? = null

    fun dir(c: Context): File? = ModelHub.selected(c, "tts_dir").takeIf { it.isNotEmpty() }?.let(::File)?.takeIf { it.isDirectory }

    fun stop() { runCatching { track?.pause(); track?.flush() } }

    @Synchronized
    fun speak(c: Context, text: String): Boolean = runCatching {
        val root = dir(c) ?: return false
        if (loaded != root.path) {
            val files = root.walkTopDown().maxDepth(3).toList()
            val model = files.first { it.name.endsWith(".onnx") }
            val d = model.parentFile!!
            val tokens = File(d, "tokens.txt").path
            val data = File(d, "espeak-ng-data").takeIf { it.exists() }?.path ?: ""
            val voices = File(d, "voices.bin")
            val config = if (voices.exists()) OfflineTtsModelConfig(
                kokoro = OfflineTtsKokoroModelConfig(
                    model = model.path, voices = voices.path, tokens = tokens, dataDir = data,
                    lexicon = d.listFiles().orEmpty().filter { it.name.startsWith("lexicon") }.joinToString(",") { it.path }
                ), numThreads = 2
            ) else OfflineTtsModelConfig(
                vits = OfflineTtsVitsModelConfig(model = model.path, tokens = tokens, dataDir = data), numThreads = 2
            )
            tts?.free()
            tts = OfflineTts(assetManager = null, config = OfflineTtsConfig(model = config))
            loaded = root.path
        }
        val sid = ModelHub.selected(c, "tts_sid").toIntOrNull() ?: 0
        val audio = tts!!.generate(text = text, sid = sid, speed = 1.0f)
        val t = AudioTrack(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).build(),
            AudioFormat.Builder().setSampleRate(audio.sampleRate).setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build(),
            audio.samples.size * 4, AudioTrack.MODE_STATIC, 0
        )
        track?.release()
        track = t
        t.write(audio.samples, 0, audio.samples.size, AudioTrack.WRITE_BLOCKING)
        t.play()
        true
    }.getOrDefault(false)
}
