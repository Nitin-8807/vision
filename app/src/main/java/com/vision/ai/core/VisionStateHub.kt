package com.vision.ai.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class AgentState {
    IDLE,
    LISTENING,
    THINKING,
    ACTING,
    SPEAKING,
    ERROR
}

enum class BrainMode(val label: String) {
    ONLINE_GEMINI("Gemini 2.5 Flash"),
    ONLINE_OPENAI("Cloud OpenAI-Compat"),
    OFFLINE_LOCAL_VLM("Local VLM (Offline)"),
    OFFLINE_RULES("Offline Rule Engine")
}

data class AgentStepLog(
    val step: Int,
    val timestamp: String,
    val thought: String,
    val action: String,
    val paramsSummary: String,
    val outcome: String,
    val ok: Boolean
)

data class NotificationEntry(
    val id: String,
    val key: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val timestamp: Long,
    val canReply: Boolean
)

/**
 * Centralized reactive telemetry hub shared by ForegroundService, AccessibilityService,
 * AgentEngine, VoicePipeline, ProactiveTriggerEngine, and Jetpack Compose HUD.
 */
object VisionStateHub {
    private val _agentState = MutableStateFlow(AgentState.IDLE)
    val agentState: StateFlow<AgentState> = _agentState.asStateFlow()

    private val _statusLine = MutableStateFlow("VISION CORE ONLINE")
    val statusLine: StateFlow<String> = _statusLine.asStateFlow()

    private val _lastResponse = MutableStateFlow("System ready. Speak a command or run an autonomous goal.")
    val lastResponse: StateFlow<String> = _lastResponse.asStateFlow()

    private val _voiceAmplitude = MutableStateFlow(0f)
    val voiceAmplitude: StateFlow<Float> = _voiceAmplitude.asStateFlow()

    private val _isOnline = MutableStateFlow(false)
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private val _activeBrain = MutableStateFlow(BrainMode.OFFLINE_RULES)
    val activeBrain: StateFlow<BrainMode> = _activeBrain.asStateFlow()

    private val _serviceRunning = MutableStateFlow(false)
    val serviceRunning: StateFlow<Boolean> = _serviceRunning.asStateFlow()

    private val _wakeWordEnabled = MutableStateFlow(false)
    val wakeWordEnabled: StateFlow<Boolean> = _wakeWordEnabled.asStateFlow()

    private val _stepLogs = MutableStateFlow<List<AgentStepLog>>(emptyList())
    val stepLogs: StateFlow<List<AgentStepLog>> = _stepLogs.asStateFlow()

    private val _notifications = MutableStateFlow<List<NotificationEntry>>(emptyList())
    val notifications: StateFlow<List<NotificationEntry>> = _notifications.asStateFlow()

    private val _proactiveAlerts = MutableStateFlow<List<String>>(emptyList())
    val proactiveAlerts: StateFlow<List<String>> = _proactiveAlerts.asStateFlow()

    private val _activeTheme = MutableStateFlow(HudThemes.VISION_CYAN)
    val activeTheme: StateFlow<HudThemePalette> = _activeTheme.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _activeGoal = MutableStateFlow<String?>(null)
    val activeGoal: StateFlow<String?> = _activeGoal.asStateFlow()

    private val _skillsVersion = MutableStateFlow(0)
    val skillsVersion: StateFlow<Int> = _skillsVersion.asStateFlow()

    private fun nowTime(): String =
        SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())

    fun setAgentState(state: AgentState, status: String? = null) {
        _agentState.value = state
        if (status != null) _statusLine.value = status
        if (state != AgentState.ERROR && state != AgentState.IDLE) {
            _lastError.value = null
        }
        if (state == AgentState.IDLE || state == AgentState.THINKING) {
            _voiceAmplitude.value = 0f
        }
    }

    fun setError(message: String) {
        _lastError.value = message
        _agentState.value = AgentState.ERROR
        _statusLine.value = "ERROR: ${message.take(48)}"
        _lastResponse.value = "ERROR: $message"
    }

    fun setLastResponse(text: String) {
        _lastResponse.value = text
    }

    fun setVoiceAmplitude(amp: Float) {
        _voiceAmplitude.value = amp.coerceIn(0f, 1f)
    }

    fun setOnline(online: Boolean) {
        _isOnline.value = online
    }

    fun setActiveBrain(mode: BrainMode) {
        _activeBrain.value = mode
    }

    fun setServiceRunning(running: Boolean) {
        _serviceRunning.value = running
    }

    fun setWakeWordEnabled(enabled: Boolean) {
        _wakeWordEnabled.value = enabled
    }

    fun setActiveTheme(palette: HudThemePalette) {
        _activeTheme.value = palette
    }

    fun setActiveGoal(goal: String?) {
        _activeGoal.value = goal
    }

    fun appendStepLog(step: Int, thought: String, action: String, params: String, outcome: String, ok: Boolean) {
        val entry = AgentStepLog(
            step = step,
            timestamp = nowTime(),
            thought = thought,
            action = action,
            paramsSummary = params,
            outcome = outcome,
            ok = ok
        )
        _stepLogs.value = (_stepLogs.value + entry).takeLast(40)
    }

    fun clearStepLogs() {
        _stepLogs.value = emptyList()
    }

    fun pushNotification(entry: NotificationEntry) {
        val updated = (_notifications.value.filterNot { it.key == entry.key } + entry)
            .sortedByDescending { it.timestamp }
            .take(25)
        _notifications.value = updated
    }

    fun removeNotificationByKey(key: String) {
        _notifications.value = _notifications.value.filterNot { it.key == key }
    }

    fun pushProactiveAlert(message: String) {
        val formatted = "[${nowTime()}] $message"
        _proactiveAlerts.value = (listOf(formatted) + _proactiveAlerts.value).take(12)
    }

    fun bumpSkillsVersion() {
        _skillsVersion.value = _skillsVersion.value + 1
    }
}
