package com.vision.ai.offline
import android.content.Context
import com.vision.ai.brain.HybridBrainRouter
import com.vision.ai.core.VisionStateHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * End-to-end Offline-First Orchestrator:
 * Silero VAD v5 -> Whisper Base/Small INT8 -> llama.cpp streaming tokens -> Kokoro-82M sentence stream
 * Optional fallback to Gemini API when online and no local GGUF is loaded.
 */
object OfflinePipelineOrchestrator {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private const val HINGLISH_SYSTEM_PROMPT =
        "You are VISION/ULTRON, a sharp, loyal, natural Hinglish AI assistant running locally on-device. " +
        "Understand Hinglish speech accurately even if transcribed in Devanagari or Roman Hindi. " +
        "Keep answers to 1-2 short, natural spoken sentences. No markdown, bullets, or emojis."

    fun ask(ctx: Context, userUtterance: String) {
        val appCtx = ctx.applicationContext
        scope.launch {
            OfflineSpeechPipeline.ensureInitialized(appCtx)
            if (OfflineLlmManager.activeModelPath.value != null) {
                OfflineSpeechPipeline.startSentenceStream()
                val reply = OfflineLlmManager.generateStreaming(
                    userText = userUtterance,
                    systemPrompt = HINGLISH_SYSTEM_PROMPT,
                    onToken = { /* UI can collect if desired */ },
                    onSentence = { sentence -> OfflineSpeechPipeline.enqueueSentence(sentence) }
                )
                OfflineSpeechPipeline.finishSentenceStream()
                if (reply.isNotBlank()) VisionStateHub.setLastResponse(reply)
            } else if (HybridBrainRouter.isNetworkOnline(appCtx)) {
                val res = HybridBrainRouter.askStructured(
                    context = appCtx,
                    prompt = userUtterance,
                    systemPrompt = "Reply ONLY as JSON: {\"action\":\"finish\",\"params\":{\"message\":\"concise Hinglish reply\"}}"
                )
                val msg = res.json.optJSONObject("params")?.optString("message").orEmpty().ifBlank { "Online reply ready." }
                VisionStateHub.setLastResponse(msg)
                OfflineSpeechPipeline.startSentenceStream()
                OfflineSpeechPipeline.enqueueSentence(msg)
                OfflineSpeechPipeline.finishSentenceStream()
            } else {
                val msg = "Koi offline LLM loaded nahi hai. Offline Models screen se Qwen ya Llama .gguf load karo."
                VisionStateHub.setLastResponse(msg)
                OfflineSpeechPipeline.startSentenceStream()
                OfflineSpeechPipeline.enqueueSentence(msg)
                OfflineSpeechPipeline.finishSentenceStream()
            }
        }
    }

    fun startHandsFree(ctx: Context) {
        OfflineSpeechPipeline.startVadListening(ctx) { heard ->
            VisionStateHub.setLastResponse("Heard: $heard")
            ask(ctx, heard)
        }
    }

    fun stopHandsFree() {
        OfflineSpeechPipeline.stopListening()
        OfflineSpeechPipeline.stopSpeaking()
        OfflineLlmManager.stopGeneration()
    }
}