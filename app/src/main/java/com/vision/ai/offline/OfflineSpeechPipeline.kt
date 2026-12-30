package com.vision.ai.offline
import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig
import com.vision.ai.core.AudioBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

/**
 * 100% Offline Voice Pipeline:
 * - Hearing (STT): Sherpa-ONNX Whisper Base INT8 (default) / Small INT8 (optional)
 * - Barge-in (VAD): Silero VAD v5 (immediately interrupts TTS when you start speaking!)
 * - Voice (TTS): Kokoro-82M INT8 sentence-by-sentence streaming -> native Android TTS fallback
 * - Syncs AudioBus.audioAmplitude for HologramOrbCanvas
 */
object OfflineSpeechPipeline {
    private const val SR = 16000
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var vad: Vad? = null
    private var stt: OfflineRecognizer? = null
    private var kokoro: OfflineTts? = null
    private var fallbackTts: TextToSpeech? = null
    private var fallbackTtsReady = false

    private var micRecord: AudioRecord? = null
    private var activeTrack: AudioTrack? = null
    private var listenJob: Job? = null
    private var ttsQueueJob: Job? = null
    private var sentenceChannel = Channel<String>(Channel.UNLIMITED)
    private val stopSpeakFlag = AtomicBoolean(false)

    fun isVadReady(ctx: Context) = OfflinePaths.vadFile(ctx).exists()
    fun isWhisperBaseReady(ctx: Context) = findWhisperFiles(OfflinePaths.sttBaseDir(ctx)) != null
    fun isWhisperSmallReady(ctx: Context) = findWhisperFiles(OfflinePaths.sttSmallDir(ctx)) != null
    fun isKokoroReady(ctx: Context) = findKokoroDir(OfflinePaths.ttsKokoroDir(ctx)) != null

    private fun findWhisperFiles(root: File): Triple<File, File, File>? {
        if (!root.exists()) return null
        val files = root.walkTopDown().maxDepth(3).filter { it.isFile }.toList()
        val enc = files.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".int8.onnx") }
            ?: files.firstOrNull { it.name.contains("encoder") && it.name.endsWith(".onnx") } ?: return null
        val dec = files.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".int8.onnx") }
            ?: files.firstOrNull { it.name.contains("decoder") && it.name.endsWith(".onnx") } ?: return null
        val tok = files.firstOrNull { it.name.endsWith("tokens.txt") } ?: return null
        return Triple(enc, dec, tok)
    }

    private fun findKokoroDir(root: File): File? {
        if (!root.exists()) return null
        val model = root.walkTopDown().maxDepth(3).firstOrNull { it.isFile && (it.name == "model.int8.onnx" || it.name == "model.onnx") }
        return model?.parentFile
    }

    suspend fun ensureInitialized(ctx: Context, useSmallWhisper: Boolean = false) = withContext(Dispatchers.IO) {
        val appCtx = ctx.applicationContext
        if (fallbackTts == null) {
            withContext(Dispatchers.Main) {
                fallbackTts = TextToSpeech(appCtx) { st ->
                    if (st == TextToSpeech.SUCCESS) {
                        fallbackTts?.language = Locale("hi", "IN")
                        fallbackTtsReady = true
                    }
                }
            }
        }
        if (vad == null && isVadReady(appCtx)) {
            try {
                vad = Vad(
                    assetManager = null,
                    config = VadModelConfig(
                        sileroVadModelConfig = SileroVadModelConfig(
                            model = OfflinePaths.vadFile(appCtx).absolutePath,
                            threshold = 0.50f,
                            minSilenceDuration = 0.45f,
                            minSpeechDuration = 0.20f,
                            windowSize = 512,
                            maxSpeechDuration = 12.0f
                        ),
                        sampleRate = SR, numThreads = 1, provider = "cpu", debug = false
                    )
                )
            } catch (_: Throwable) {}
        }
        if (stt == null) {
            val chosen = File(com.vision.ai.models.ModelHub.selected(appCtx, "stt_dir"))
            val targetDir = if (chosen.isDirectory) chosen else if (useSmallWhisper && isWhisperSmallReady(appCtx)) OfflinePaths.sttSmallDir(appCtx) else OfflinePaths.sttBaseDir(appCtx)
            findWhisperFiles(targetDir)?.let { (enc, dec, tok) ->
                try {
                    stt = OfflineRecognizer(
                        config = OfflineRecognizerConfig(
                            modelConfig = OfflineModelConfig(
                                whisper = OfflineWhisperModelConfig(
                                    encoder = enc.absolutePath,
                                    decoder = dec.absolutePath,
                                    language = "hi", // Best multilingual Hindi/Hinglish decoding
                                    task = "transcribe",
                                    tailPaddings = 1000
                                ),
                                tokens = tok.absolutePath,
                                numThreads = 4,
                                provider = "cpu",
                                debug = false
                            )
                        )
                    )
                } catch (_: Throwable) {}
            }
        }
        if (kokoro == null) {
            findKokoroDir(OfflinePaths.ttsKokoroDir(appCtx))?.let { dir ->
                val modelFile = File(dir, "model.int8.onnx").takeIf { it.exists() } ?: File(dir, "model.onnx")
                val voices = File(dir, "voices.bin")
                val tokens = File(dir, "tokens.txt")
                val espeak = File(dir, "espeak-ng-data")
                val lexicon = File(dir, "lexicon-us-en.txt").takeIf { it.exists() }?.absolutePath.orEmpty()
                if (modelFile.exists() && voices.exists() && tokens.exists()) {
                    try {
                        kokoro = OfflineTts(
                            assetManager = null,
                            config = OfflineTtsConfig(
                                model = OfflineTtsModelConfig(
                                    kokoro = OfflineTtsKokoroModelConfig(
                                        model = modelFile.absolutePath,
                                        voices = voices.absolutePath,
                                        tokens = tokens.absolutePath,
                                        dataDir = if (espeak.exists()) espeak.absolutePath else "",
                                        lexicon = lexicon,
                                        lengthScale = 1.0f
                                    ),
                                    numThreads = 2,
                                    provider = "cpu",
                                    debug = false
                                ),
                                maxNumSentences = 1
                            )
                        )
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    /** Continuous listening with Silero VAD v5 barge-in: cuts TTS instantly when user speaks! */
    @SuppressLint("MissingPermission")
    fun startVadListening(ctx: Context, onUtterance: (String) -> Unit) {
        stopListening()
        val appCtx = ctx.applicationContext
        listenJob = scope.launch {
            ensureInitialized(appCtx)
            val minBuf = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
            val rec = try {
                AudioRecord(MediaRecorder.AudioSource.VOICE_COMMUNICATION, SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, minBuf * 2)
            } catch (_: Exception) { return@launch }
            if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return@launch }

            micRecord = rec
            AudioBus.setListening(true)
            val sBuf = ShortArray(512)
            val fBuf = FloatArray(512)
            val speechAccum = ArrayList<Float>(SR * 4)
            var inSpeech = false
            var silenceFrames = 0

            try {
                rec.startRecording()
                while (listenJob?.isActive == true) {
                    val read = rec.read(sBuf, 0, sBuf.size)
                    if (read <= 0) continue

                    var sumSq = 0.0
                    for (i in 0 until read) {
                        val fv = sBuf[i] / 32768f
                        fBuf[i] = fv
                        sumSq += fv * fv
                    }
                    val rms = sqrt(sumSq / read).toFloat()
                    if (!AudioBus.isSpeaking.value) AudioBus.setAmplitude((rms * 5.0f).coerceIn(0f, 1f))

                    val v = vad
                    if (v != null && read == 512) {
                        v.acceptWaveform(fBuf)
                        val detected = v.isSpeechDetected()
                        AudioBus.setVadSpeech(detected)
                        if (detected) {
                            // Barge-in! Stop Kokoro/Android TTS immediately when user starts speaking!
                            if (AudioBus.isSpeaking.value) {
                                stopSpeaking()
                                OfflineLlmManager.stopGeneration()
                            }
                            inSpeech = true
                            silenceFrames = 0
                            for (i in 0 until read) speechAccum.add(fBuf[i])
                        } else if (inSpeech) {
                            silenceFrames++
                            for (i in 0 until read) speechAccum.add(fBuf[i])
                            if (silenceFrames > 14) { // ~450ms silence ends utterance
                                val samples = speechAccum.toFloatArray()
                                speechAccum.clear(); inSpeech = false; silenceFrames = 0; v.clear()
                                if (samples.size > SR / 3) {
                                    val text = transcribeFloatSamples(samples)
                                    if (text.isNotBlank()) onUtterance(text)
                                }
                            }
                        }
                    } else {
                        // Simple RMS fallback when Silero VAD isn't downloaded yet
                        if (rms > 0.035f) {
                            if (AudioBus.isSpeaking.value) stopSpeaking()
                            inSpeech = true; silenceFrames = 0
                            for (i in 0 until read) speechAccum.add(fBuf[i])
                        } else if (inSpeech) {
                            silenceFrames++
                            if (silenceFrames > 20) {
                                val samples = speechAccum.toFloatArray()
                                speechAccum.clear(); inSpeech = false; silenceFrames = 0
                                if (samples.size > SR / 3) {
                                    val text = transcribeFloatSamples(samples)
                                    if (text.isNotBlank()) onUtterance(text)
                                }
                            }
                        }
                    }
                }
            } finally {
                AudioBus.setListening(false)
                AudioBus.setVadSpeech(false)
                try { rec.stop() } catch (_: Exception) {}
                try { rec.release() } catch (_: Exception) {}
                if (micRecord === rec) micRecord = null
            }
        }
    }

    private fun transcribeFloatSamples(samples: FloatArray): String {
        val rec = stt ?: return ""
        val stream = rec.createStream()
        return try {
            stream.acceptWaveform(samples, SR)
            rec.decode(stream)
            rec.getResult(stream).text.trim()
        } catch (_: Throwable) { "" }
        finally { stream.release() }
    }

    fun startSentenceStream() {
        stopSpeaking()
        stopSpeakFlag.set(false)
        sentenceChannel = Channel(Channel.UNLIMITED)
        ttsQueueJob = scope.launch {
            AudioBus.setSpeaking(true)
            try {
                for (sentence in sentenceChannel) {
                    if (stopSpeakFlag.get()) break
                    speakSingleSentenceBlocking(sentence)
                }
            } finally {
                AudioBus.setSpeaking(false)
            }
        }
    }

    fun enqueueSentence(sentence: String) {
        if (!stopSpeakFlag.get() && sentence.isNotBlank()) sentenceChannel.trySend(sentence.trim())
    }

    fun finishSentenceStream() { sentenceChannel.close() }

    private suspend fun speakSingleSentenceBlocking(text: String) {
        val k = kokoro
        if (k != null) {
            try {
                val audio = k.generate(text = text, sid = 0, speed = 1.05f)
                val floats = audio.samples
                val sr = audio.sampleRate
                if (floats.isNotEmpty() && sr > 0 && !stopSpeakFlag.get()) {
                    playFloatsWithAmplitude(floats, sr)
                    return
                }
            } catch (_: Throwable) {}
        }
        // Native Android TTS fallback when Kokoro model isn't installed yet
        if (fallbackTtsReady && !stopSpeakFlag.get()) {
            fallbackTts?.speak(text, TextToSpeech.QUEUE_ADD, null, "off_${System.currentTimeMillis()}")
            delay((text.length * 55L).coerceIn(500L, 6000L))
        }
    }

    private fun playFloatsWithAmplitude(samples: FloatArray, sr: Int) {
        val minBuf = AudioTrack.getMinBufferSize(sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT).coerceAtLeast(4096)
        val track = try {
            AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(sr).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(minBuf * 2).setTransferMode(AudioTrack.MODE_STREAM).build()
        } catch (_: Exception) { return }
        activeTrack = track
        try {
            track.play()
            val pcm = ShortArray(1024)
            var off = 0
            while (off < samples.size && !stopSpeakFlag.get()) {
                val count = minOf(pcm.size, samples.size - off)
                var sq = 0.0
                for (i in 0 until count) {
                    val s = samples[off + i].coerceIn(-1f, 1f)
                    sq += s * s
                    pcm[i] = (s * 32767f).toInt().toShort()
                }
                AudioBus.setAmplitude((sqrt(sq / count).toFloat() * 4.5f).coerceIn(0f, 1f))
                track.write(pcm, 0, count)
                off += count
            }
        } finally {
            try { track.stop(); track.release() } catch (_: Exception) {}
            if (activeTrack === track) activeTrack = null
        }
    }

    fun stopSpeaking() {
        stopSpeakFlag.set(true)
        ttsQueueJob?.cancel(); ttsQueueJob = null
        try { sentenceChannel.close() } catch (_: Exception) {}
        try { activeTrack?.pause(); activeTrack?.flush(); activeTrack?.stop(); activeTrack?.release() } catch (_: Exception) {}
        activeTrack = null
        try { fallbackTts?.stop() } catch (_: Exception) {}
        AudioBus.setSpeaking(false)
    }

    fun stopListening() {
        listenJob?.cancel(); listenJob = null
        try { micRecord?.stop(); micRecord?.release() } catch (_: Exception) {}
        micRecord = null
        AudioBus.setListening(false)
        AudioBus.setVadSpeech(false)
    }

    /** Full native cleanup for 6GB RAM safety. */
    fun releaseAll() {
        stopListening(); stopSpeaking()
        try { vad?.release() } catch (_: Throwable) {}
        try { stt?.release() } catch (_: Throwable) {}
        try { kokoro?.free() } catch (_: Throwable) {}
        vad = null; stt = null; kokoro = null
    }
}