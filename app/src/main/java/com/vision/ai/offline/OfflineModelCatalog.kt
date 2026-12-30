package com.vision.ai.offline
import android.content.Context
import java.io.File

enum class ModelKind { LLM_GGUF, STT_ARCHIVE, TTS_ARCHIVE, VAD_ONNX }

data class CuratedModelSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val fileName: String,
    val url: String,
    val approxSizeMb: Long,
    val kind: ModelKind,
    val recommendedFor6Gb: Boolean = true
)

data class LocalGgufModel(
    val file: File,
    val name: String,
    val sizeMb: Long,
    val isActive: Boolean
)

object OfflinePaths {
    fun modelsRoot(ctx: Context): File = File(ctx.filesDir, "models").apply { mkdirs() }
    fun llmDir(ctx: Context): File = File(modelsRoot(ctx), "llm").apply { mkdirs() }
    fun sttBaseDir(ctx: Context): File = File(modelsRoot(ctx), "stt/whisper-base").apply { mkdirs() }
    fun sttSmallDir(ctx: Context): File = File(modelsRoot(ctx), "stt/whisper-small").apply { mkdirs() }
    fun ttsKokoroDir(ctx: Context): File = File(modelsRoot(ctx), "tts/kokoro").apply { mkdirs() }
    fun vadFile(ctx: Context): File = File(modelsRoot(ctx), "vad/silero_vad.onnx").apply { parentFile?.mkdirs() }
}

object OfflineModelCatalog {
    val LLM_MODELS: List<CuratedModelSpec> = listOf(
        CuratedModelSpec(
            id = "qwen25_1_5b",
            title = "Qwen2.5-1.5B-Instruct (Q4_K_M)",
            subtitle = "Best Hinglish/reasoning balance • ~1.4 GB RAM",
            fileName = "Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            approxSizeMb = 986L,
            kind = ModelKind.LLM_GGUF,
            recommendedFor6Gb = true
        ),
        CuratedModelSpec(
            id = "llama32_1b",
            title = "Llama-3.2-1B-Instruct (Q4_K_M)",
            subtitle = "Fastest on 6GB / mid-range CPUs • ~1.1 GB RAM",
            fileName = "Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            approxSizeMb = 808L,
            kind = ModelKind.LLM_GGUF,
            recommendedFor6Gb = true
        ),
        CuratedModelSpec(
            id = "gemma2_2b",
            title = "Gemma-2-2B-it (Q4_K_M)",
            subtitle = "High quality • Tight on 6GB RAM (close heavy apps)",
            fileName = "gemma-2-2b-it-Q4_K_M.gguf",
            url = "https://huggingface.co/bartowski/gemma-2-2b-it-GGUF/resolve/main/gemma-2-2b-it-Q4_K_M.gguf",
            approxSizeMb = 1708L,
            kind = ModelKind.LLM_GGUF,
            recommendedFor6Gb = false
        )
    )

    val VOICE_MODELS: List<CuratedModelSpec> = listOf(
        CuratedModelSpec(
            id = "silero_vad_v5",
            title = "Silero VAD v5",
            subtitle = "Instant barge-in speech detector (~644 KB)",
            fileName = "silero_vad.onnx",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx",
            approxSizeMb = 1L,
            kind = ModelKind.VAD_ONNX
        ),
        CuratedModelSpec(
            id = "whisper_base_int8",
            title = "Whisper Base INT8 (Default STT)",
            subtitle = "Hindi/Hinglish/English offline STT (~198 MB)",
            fileName = "sherpa-onnx-whisper-base.tar.bz2",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            approxSizeMb = 198L,
            kind = ModelKind.STT_ARCHIVE
        ),
        CuratedModelSpec(
            id = "whisper_small_int8",
            title = "Whisper Small INT8 (Optional STT)",
            subtitle = "Higher accuracy • slower load (~610 MB)",
            fileName = "sherpa-onnx-whisper-small.tar.bz2",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-small.tar.bz2",
            approxSizeMb = 610L,
            kind = ModelKind.STT_ARCHIVE,
            recommendedFor6Gb = false
        ),
        CuratedModelSpec(
            id = "kokoro_82m_int8",
            title = "Kokoro-82M INT8 (Neural TTS)",
            subtitle = "Natural multi-language voice",
            fileName = "kokoro-int8-multi-lang-v1_0.tar.bz2",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            approxSizeMb = 130L,
            kind = ModelKind.TTS_ARCHIVE
        )
    )

    fun normalizeDownloadUrl(raw: String): String {
        val clean = raw.trim()
        // Auto-convert Hugging Face HTML /blob/ URLs to direct raw /resolve/ downloads!
        return if (clean.contains("huggingface.co/") && clean.contains("/blob/")) {
            clean.replace("/blob/", "/resolve/")
        } else clean
    }
}