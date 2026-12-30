package com.vision.ai.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.vision.ai.core.AgentState
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Freefall-style ultra-fast voice pipeline with:
 * - Instant barge-in interruption (calling startListening immediately kills TTS)
 * - Parallel execution support (speech doesn't block UI actions)
 * - Live microphone & neural TTS amplitude synced to Compose 3D hologram
 * - Dual TTS: Offline Neural (Supertonic 3 24 kHz) -> Android offline System TTS
 */
object VisionVoicePipeline {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var systemTts: TextToSpeech? = null
    private var systemTtsReady = false
    private var speakJob: Job? = null
    @Volatile private var isSpeaking = false
    private var alwaysListeningJob: Job? = null
    private var alwaysListeningActive = false

    fun ensureTts(context: Context) {
        if (systemTts != null) return
        val appCtx = context.applicationContext
        mainHandler.post {
            if (systemTts != null) return@post
            systemTts = TextToSpeech(appCtx) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    systemTtsReady = true
                    systemTts?.language = Locale("hi", "IN")
                    systemTts?.setSpeechRate(1.05f)
                    systemTts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            VisionStateHub.setAgentState(AgentState.SPEAKING, "SPEAKING • SYSTEM TTS")
                        }

                        override fun onDone(utteranceId: String?) {
                            VisionStateHub.setVoiceAmplitude(0f)
                            isSpeaking = false
                            if (VisionStateHub.agentState.value == AgentState.SPEAKING) {
                                VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            VisionStateHub.setVoiceAmplitude(0f)
                            isSpeaking = false
                            if (VisionStateHub.agentState.value == AgentState.SPEAKING) {
                                VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                            }
                        }
                    })
                }
            }
        }
    }

    /**
     * Non-blocking speech output so UI actions run in parallel without waiting for speech end.
     */
    fun speak(context: Context, text: String, onComplete: (() -> Unit)? = null) {
        val clean = OfflineNeuralTtsManager.cleanText(text)
        if (clean.isBlank()) {
            onComplete?.invoke()
            return
        }
        val appCtx = context.applicationContext
        stopSpeaking()
        ensureTts(appCtx)

        // Fast preinstalled System TTS is the default voice (Maya AI style instant response).
        // Neural Supertonic 3 is used only when the user explicitly prefers HD voice.
        val useNeural = VisionPrefs.isNeuralVoicePreferred(appCtx) &&
            VisionPrefs.getNeuralVoiceEnabled(appCtx) &&
            OfflineNeuralTtsManager.isModelReady(appCtx)

        // Downloaded neural voice (Kokoro/Piper) only when user prefers HD neural voice
        if (useNeural && com.vision.ai.models.DownloadedVoice.dir(appCtx) != null) {
            isSpeaking = true
            speakJob = scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                if (com.vision.ai.models.DownloadedVoice.speak(appCtx, clean)) onComplete?.invoke()
                else com.vision.ai.models.ModelHub.select(appCtx, "tts_dir", "")
                isSpeaking = false
            }
            return
        }

        if (useNeural) {
            speakJob = scope.launch {
                val ok = OfflineNeuralTtsManager.speakBlocking(
                    context = appCtx,
                    rawText = clean,
                    sid = VisionPrefs.getNeuralSpeakerId(appCtx),
                    speed = VisionPrefs.getNeuralSpeed(appCtx),
                    steps = VisionPrefs.getNeuralSteps(appCtx),
                    langMode = VisionPrefs.getNeuralLangMode(appCtx),
                    onStarted = {
                        isSpeaking = true
                        VisionStateHub.setAgentState(AgentState.SPEAKING, "SPEAKING • NEURAL 24kHz")
                    },
                    onAmplitude = { amp ->
                        VisionStateHub.setVoiceAmplitude(amp)
                    },
                    onFinished = {
                        isSpeaking = false
                        VisionStateHub.setVoiceAmplitude(0f)
                        if (VisionStateHub.agentState.value == AgentState.SPEAKING) {
                            VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                        }
                        onComplete?.invoke()
                    }
                )
                if (!ok) {
                    speakSystem(clean, onComplete)
                }
            }
        } else {
            speakSystem(clean, onComplete)
        }
    }

    private fun speakSystem(text: String, onComplete: (() -> Unit)?) {
        mainHandler.post {
            if (systemTtsReady) {
                isSpeaking = true
                VisionStateHub.setAgentState(AgentState.SPEAKING, "SPEAKING • SYSTEM TTS")
                systemTts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vis_${System.currentTimeMillis()}")
                // Auto-clear speaking flag after a reasonable timeout (TTS callback may not fire on all devices)
                mainHandler.postDelayed({ isSpeaking = false }, 5000L)
            }
            onComplete?.invoke()
        }
    }

    fun stopSpeaking() {
        com.vision.ai.models.DownloadedVoice.stop()
        speakJob?.cancel()
        speakJob = null
        OfflineNeuralTtsManager.stop()
        // Smooth stop: only call stop() if TTS is actively speaking, avoids beep/click
        try { if (isSpeaking) systemTts?.stop() } catch (_: Exception) {}
        isSpeaking = false
        VisionStateHub.setVoiceAmplitude(0f)
    }

    /**
     * Starts listening with immediate barge-in (interrupts active speech instantly).
     * No beep: only stops TTS if something is actually speaking.
     */
    fun startListening(
        context: Context,
        onResult: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        // Only interrupt if TTS is actually active — avoids audible click/beep on silent stop
        if (isSpeaking || systemTtsReady) {
            stopSpeaking()
        }
        val appCtx = context.applicationContext
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) {
                    onError("Speech recognition service unavailable on this device.")
                    return@post
                }
                speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appCtx).apply {
                    setRecognitionListener(object : RecognitionListener {
                        override fun onReadyForSpeech(params: Bundle?) {
                            VisionStateHub.setAgentState(AgentState.LISTENING, "LISTENING...")
                        }

                        override fun onBeginningOfSpeech() {
                            stopSpeaking()
                        }

                        override fun onRmsChanged(rmsdB: Float) {
                            val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                            VisionStateHub.setVoiceAmplitude(normalized)
                        }

                        override fun onBufferReceived(buffer: ByteArray?) {}

                        override fun onEndOfSpeech() {
                            VisionStateHub.setVoiceAmplitude(0f)
                            VisionStateHub.setAgentState(AgentState.THINKING, "PROCESSING...")
                        }

                        override fun onError(error: Int) {
                            VisionStateHub.setVoiceAmplitude(0f)
                            val msg = when (error) {
                                SpeechRecognizer.ERROR_NO_MATCH -> "No speech heard."
                                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out."
                                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                                SpeechRecognizer.ERROR_NETWORK -> "Speech network error (try offline voice pack)."
                                else -> "Speech error ($error)"
                            }
                            VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                            onError(msg)
                        }

                        override fun onResults(results: Bundle?) {
                            val text = results
                                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                ?.firstOrNull()
                                ?.trim()
                                .orEmpty()
                            VisionStateHub.setVoiceAmplitude(0f)
                            if (text.isNotEmpty()) {
                                onResult(text)
                            } else {
                                VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                            }
                        }

                        override fun onPartialResults(partialResults: Bundle?) {}
                        override fun onEvent(eventType: Int, params: Bundle?) {}
                    })
                }

                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    if (!VisionStateHub.isOnline.value || VisionPrefs.isForceOffline(appCtx)) {
                        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                    }
                }
                speechRecognizer?.startListening(intent)
            } catch (e: Exception) {
                VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                onError("Mic start failed: ${e.message}")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
            } catch (_: Exception) {}
            VisionStateHub.setVoiceAmplitude(0f)
        }
    }

    /** Background wake-word loop: keeps mic open in the foreground service and submits heard text to the agent. */
    fun startAlwaysListening(context: Context) {
        if (alwaysListeningActive) return
        alwaysListeningActive = true
        val appCtx = context.applicationContext
        alwaysListeningJob = scope.launch {
            while (alwaysListeningActive && isActive) {
                try {
                    withContext(Dispatchers.Main) {
                        if (!SpeechRecognizer.isRecognitionAvailable(appCtx)) {
                            alwaysListeningActive = false
                            return@launch
                        }
                        speechRecognizer?.destroy()
                        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appCtx).apply {
                            setRecognitionListener(object : RecognitionListener {
                                override fun onReadyForSpeech(params: Bundle?) {
                                    VisionStateHub.setAgentState(AgentState.LISTENING, "ALWAYS LISTENING...")
                                }
                                override fun onBeginningOfSpeech() { stopSpeaking() }
                                override fun onRmsChanged(rmsdB: Float) {
                                    val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                                    VisionStateHub.setVoiceAmplitude(normalized)
                                }
                                override fun onBufferReceived(buffer: ByteArray?) {}
                                override fun onEndOfSpeech() {
                                    VisionStateHub.setVoiceAmplitude(0f)
                                    VisionStateHub.setAgentState(AgentState.THINKING, "PROCESSING...")
                                }
                                override fun onError(error: Int) {
                                    VisionStateHub.setVoiceAmplitude(0f)
                                    // Restart immediately — never stop listening
                                    if (alwaysListeningActive) {
                                        mainHandler.postDelayed({ startAlwaysListening(context) }, 800L)
                                    }
                                    VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                                }
                                override fun onResults(results: Bundle?) {
                                    val text = results
                                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                        ?.firstOrNull()
                                        ?.trim()
                                        .orEmpty()
                                    VisionStateHub.setVoiceAmplitude(0f)
                                    if (text.isNotEmpty()) {
                                        VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                                        VisionAgentEngine.submitGoal(appCtx, text, includeScreenshots = false)
                                    }
                                    // Restart for continuous listening
                                    if (alwaysListeningActive) {
                                        mainHandler.postDelayed({ startAlwaysListening(context) }, 600L)
                                    }
                                }
                                override fun onPartialResults(partialResults: Bundle?) {}
                                override fun onEvent(eventType: Int, params: Bundle?) {}
                            })
                        }
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                        }
                        speechRecognizer?.startListening(intent)
                    }
                } catch (e: Exception) {
                    VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
                    if (alwaysListeningActive) {
                        mainHandler.postDelayed({ startAlwaysListening(context) }, 2000L)
                    }
                }
            }
        }
    }

    fun stopAlwaysListening() {
        alwaysListeningActive = false
        alwaysListeningJob?.cancel()
        alwaysListeningJob = null
        stopListening()
        VisionStateHub.setVoiceAmplitude(0f)
        VisionStateHub.setAgentState(AgentState.IDLE, "VISION READY")
    }
}
