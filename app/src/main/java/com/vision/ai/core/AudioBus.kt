package com.vision.ai.core
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared audio telemetry bus syncing Mic & TTS RMS amplitude to HologramOrbCanvas
 * without touching existing Accessibility or Notification services.
 */
object AudioBus {
    private val _audioAmplitude = MutableStateFlow(0f)
    val audioAmplitude: StateFlow<Float> = _audioAmplitude.asStateFlow()

    private val _vadSpeechDetected = MutableStateFlow(false)
    val vadSpeechDetected: StateFlow<Boolean> = _vadSpeechDetected.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    fun setAmplitude(amp: Float) {
        val clamped = amp.coerceIn(0f, 1f)
        _audioAmplitude.value = clamped
        VisionStateHub.setVoiceAmplitude(clamped)
    }

    fun setVadSpeech(active: Boolean) { _vadSpeechDetected.value = active }
    fun setSpeaking(active: Boolean) {
        _isSpeaking.value = active
        if (!active && !_isListening.value) setAmplitude(0f)
    }
    fun setListening(active: Boolean) {
        _isListening.value = active
        if (!active && !_isSpeaking.value) setAmplitude(0f)
    }
}