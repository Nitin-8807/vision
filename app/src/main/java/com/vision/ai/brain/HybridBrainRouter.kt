package com.vision.ai.brain

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.vision.ai.core.BrainMode
import com.vision.ai.core.SecureKeyVault
import com.vision.ai.core.VisionMemory
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub
import com.vision.ai.skills.SkillRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class BrainResponse(
    val ok: Boolean,
    val json: JSONObject,
    val source: BrainMode,
    val latencyMs: Long,
    val error: String? = null
)

/**
 * Unblind-style resilient Hybrid Brain Router:
 * Online  -> Google Gemini 2.5 Flash -> Optional OpenAI-compatible cloud endpoint
 * Offline -> Local VLM endpoint (http://127.0.0.1:8080/v1/chat/completions) -> Offline Rule Engine
 * Never crashes on network loss or malformed JSON.
 */
object HybridBrainRouter {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .build()

    private val localClient = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun isNetworkOnline(context: Context): Boolean {
        if (VisionPrefs.isForceOffline(context)) return false
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        val online = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        VisionStateHub.setOnline(online)
        return online
    }

    suspend fun askStructured(
        context: Context,
        prompt: String,
        systemPrompt: String,
        screenshotBase64: String? = null,
        isAgentStep: Boolean = false
    ): BrainResponse = withContext(Dispatchers.IO) {
        val fullSystem = systemPrompt + SkillRegistry.getAgentPromptAddon(context)
        val errors = mutableListOf<String>()
        val online = isNetworkOnline(context)

        // 1. Online primary: Google Gemini API
        if (online) {
            val geminiKey = SecureKeyVault.get(context, SecureKeyVault.KEY_GEMINI)
            if (geminiKey.isNotBlank()) {
                val start = System.currentTimeMillis()
                try {
                    val raw = callGemini(geminiKey, VisionPrefs.getGeminiModel(context), fullSystem, prompt, screenshotBase64)
                    val parsed = extractJsonStrict(raw)
                    val ms = System.currentTimeMillis() - start
                    VisionStateHub.setActiveBrain(BrainMode.ONLINE_GEMINI)
                    VisionMemory.addTrace(context, "gemini", prompt, ms, parsed != null)
                    if (parsed != null) return@withContext BrainResponse(true, parsed, BrainMode.ONLINE_GEMINI, ms)
                    errors.add("Gemini returned malformed JSON.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val ms = System.currentTimeMillis() - start
                    VisionMemory.addTrace(context, "gemini", prompt, ms, false)
                    errors.add("Gemini: ${e.message}")
                }
            }

            // 2. Online secondary: OpenAI-compatible endpoint (OpenRouter / NVIDIA / OpenAI)
            val openAiKey = SecureKeyVault.get(context, SecureKeyVault.KEY_OPENAI_COMPAT)
            if (openAiKey.isNotBlank()) {
                val start = System.currentTimeMillis()
                try {
                    val raw = callOpenAiCompat(
                        httpClient = client,
                        url = VisionPrefs.getOpenAiUrl(context),
                        apiKey = openAiKey,
                        model = VisionPrefs.getOpenAiModel(context),
                        systemPrompt = fullSystem,
                        userPrompt = prompt,
                        imageBase64 = screenshotBase64
                    )
                    val parsed = extractJsonStrict(raw)
                    val ms = System.currentTimeMillis() - start
                    VisionStateHub.setActiveBrain(BrainMode.ONLINE_OPENAI)
                    VisionMemory.addTrace(context, "openai", prompt, ms, parsed != null)
                    if (parsed != null) return@withContext BrainResponse(true, parsed, BrainMode.ONLINE_OPENAI, ms)
                    errors.add("OpenAI-compat returned malformed JSON.")
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val ms = System.currentTimeMillis() - start
                    VisionMemory.addTrace(context, "openai", prompt, ms, false)
                    errors.add("Cloud: ${e.message}")
                }
            }
        }

        // 3. Offline / Local VLM endpoint (Ollama / llama.cpp / Qwen3-VL)
        run {
            val localUrl = VisionPrefs.getLocalVlmUrl(context)
            val localModel = VisionPrefs.getLocalVlmModel(context)
            val localToken = SecureKeyVault.get(context, SecureKeyVault.KEY_LOCAL_VLM_TOKEN)
            val start = System.currentTimeMillis()
            try {
                val raw = callOpenAiCompat(
                    httpClient = localClient,
                    url = localUrl,
                    apiKey = localToken,
                    model = localModel,
                    systemPrompt = fullSystem,
                    userPrompt = prompt,
                    imageBase64 = screenshotBase64
                )
                val parsed = extractJsonStrict(raw)
                val ms = System.currentTimeMillis() - start
                VisionStateHub.setActiveBrain(BrainMode.OFFLINE_LOCAL_VLM)
                VisionMemory.addTrace(context, "local_vlm", prompt, ms, parsed != null)
                if (parsed != null) return@withContext BrainResponse(true, parsed, BrainMode.OFFLINE_LOCAL_VLM, ms)
                errors.add("Local VLM returned malformed JSON.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                errors.add("LocalVLM: ${e.message?.take(60)}")
            }
        }

        // 4. Final resilient fallback: Offline Rule Engine (never falsely claims success on agent tasks!)
        VisionStateHub.setActiveBrain(BrainMode.OFFLINE_RULES)
        if (isAgentStep) {
            val reason = if (errors.isEmpty()) {
                "No AI API key configured and local VLM (127.0.0.1:8080) unreachable."
            } else {
                errors.joinToString(" | ").take(240)
            }
            val failJson = JSONObject()
                .put("thought", "All AI backends failed; halting honestly instead of guessing.")
                .put("action", "error")
                .put("params", JSONObject().put("message", reason))
            return@withContext BrainResponse(false, failJson, BrainMode.OFFLINE_RULES, 0L, reason)
        }

        val instant = SkillRegistry.tryExecuteInstant(context, prompt)
        val fallbackJson = if (instant != null) {
            JSONObject()
                .put("thought", "Handled by Offline Rule Engine.")
                .put("action", "finish")
                .put("params", JSONObject().put("message", instant.message).put("speak", instant.speakText))
        } else {
            val errSummary = if (errors.isEmpty()) "Add a Gemini API key or start local VLM." else errors.first()
            JSONObject()
                .put("thought", "Offline and no rule matched.")
                .put("action", "error")
                .put("params", JSONObject().put("message", "Offline mode: $errSummary"))
        }
        BrainResponse(instant != null, fallbackJson, BrainMode.OFFLINE_RULES, 0L, if (instant == null) errors.joinToString(" | ") else null)
    }

    private fun callGemini(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String?
    ): String {
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent?key=$apiKey"
        val parts = JSONArray().put(JSONObject().put("text", userPrompt))
        if (!imageBase64.isNullOrBlank()) {
            parts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject().put("mimeType", "image/jpeg").put("data", imageBase64)
                )
            )
        }
        val payload = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("temperature", 0.2))

        val req = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .build()

        client.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${body.take(120)}")
            val json = JSONObject(body)
            return json.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?.optJSONObject(0)
                ?.optString("text")
                .orEmpty()
        }
    }

    private fun callOpenAiCompat(
        httpClient: OkHttpClient,
        url: String,
        apiKey: String,
        model: String,
        systemPrompt: String,
        userPrompt: String,
        imageBase64: String?
    ): String {
        val userContent: Any = if (imageBase64.isNullOrBlank()) {
            userPrompt
        } else {
            JSONArray()
                .put(JSONObject().put("type", "text").put("text", userPrompt))
                .put(
                    JSONObject().put("type", "image_url")
                        .put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$imageBase64"))
                )
        }
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", systemPrompt))
            .put(JSONObject().put("role", "user").put("content", userContent))

        val payload = JSONObject()
            .put("model", model)
            .put("temperature", 0.2)
            .put("messages", messages)

        val rb = Request.Builder()
            .url(url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
        if (apiKey.isNotBlank()) rb.addHeader("Authorization", "Bearer $apiKey")

        httpClient.newCall(rb.build()).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}: ${body.take(120)}")
            return JSONObject(body)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
        }
    }

    /**
     * Strict JSON extractor handling optional ```json fences without silently swallowing errors.
     */
    fun extractJsonStrict(raw: String): JSONObject? {
        val trimmed = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val start = trimmed.indexOf('{')
        val end = trimmed.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        return try {
            val obj = JSONObject(trimmed.substring(start, end + 1))
            if (obj.has("action")) obj else null
        } catch (_: Exception) {
            null
        }
    }
}
