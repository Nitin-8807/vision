package com.vision.ai.overlay

import android.content.Context
import com.vision.ai.brain.VisionAgentEngine
import com.vision.ai.core.AgentState
import com.vision.ai.core.VisionStateHub
import com.vision.ai.voice.VisionVoicePipeline
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService

/** Offline, bina beep ke lagatar sunna (Vosk). */
class WakeWord(private val context: Context, private val commands: QuickCommands) : RecognitionListener {
    private var service: SpeechService? = null
    private var stopped = false

    fun start() = StorageService.unpack(context, "model-hi", "model",
        { model: Model ->
            if (!stopped) service = SpeechService(Recognizer(model, 16000f), 16000f).also { it.startListening(this) }
        },
        { e -> VisionStateHub.setAgentState(AgentState.IDLE, "Voice model error: ${e.message}") })

    fun stop() {
        stopped = true
        service?.stop()
        service?.shutdown()
        service = null
    }

    override fun onResult(hypothesis: String) {
        if (VisionStateHub.agentState.value == AgentState.SPEAKING) return
        val heard = JSONObject(hypothesis).optString("text").trim()
        if (heard.isEmpty()) return
        val match = Regex("vision|विज़न|विजन|विज़न").find(heard)
        val on = context.getSharedPreferences("vision_tts", 0).getBoolean("wake", true)
        val cmd = when {
            armed -> heard
            on && match != null -> heard.substring(match.range.last + 1).trim()
            else -> return
        }
        armed = cmd.isEmpty()
        if (cmd.isEmpty()) VisionVoicePipeline.speak(context, "Haan boliye")
        else if (!commands.handle(cmd)) VisionAgentEngine.submitGoal(context, cmd)
    }

    override fun onPartialResult(hypothesis: String) {}
    override fun onFinalResult(hypothesis: String) {}
    override fun onError(e: Exception) {
        VisionStateHub.setAgentState(AgentState.IDLE, "Mic error: ${e.message}")
    }
    override fun onTimeout() {}

    companion object {
        /** Orb tap ke baad agla vaakya seedha command hai. */
        @Volatile var armed = false
    }
}
