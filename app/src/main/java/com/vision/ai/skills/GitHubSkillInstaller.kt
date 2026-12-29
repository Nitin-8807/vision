package com.vision.ai.skills

import android.content.Context
import com.vision.ai.core.SecureKeyVault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Installs declarative skills directly from ANY public GitHub repository or raw URL.
 * Supports:
 * - `owner/repo` shorthand (checks skill.json, vision-skill.json, SKILL.md, README.md on main/master)
 * - GitHub blob URLs (auto-converted to raw.githubusercontent.com)
 * - Direct raw JSON or Markdown SKILL.md URLs
 *
 * Security: Strictly declarative only (prompt instructions + trigger phrases + safe action steps).
 * Never downloads or executes remote code/APKs/DEX/binaries.
 */
object GitHubSkillInstaller {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val ALLOWED_ACTIONS = setOf(
        "torch_on", "torch_off", "set_volume", "volume_up", "volume_down",
        "brightness", "wifi_settings", "bluetooth_settings", "open_app",
        "back", "home", "recents", "notifications", "media_control",
        "set_timer", "search_files", "speak", "weather"
    )

    suspend fun installFromInput(context: Context, rawInput: String): Result<InstalledSkill> = withContext(Dispatchers.IO) {
        val input = rawInput.trim()
        if (input.isEmpty()) return@withContext Result.failure(IllegalArgumentException("Enter a GitHub repo (owner/repo) or URL."))

        val token = SecureKeyVault.get(context, SecureKeyVault.KEY_GITHUB_TOKEN)
        val candidates = resolveCandidateUrls(input)
        val sourceLabel = normalizeSourceLabel(input)

        var lastError = "No skill manifest (skill.json / SKILL.md) found."
        for (url in candidates) {
            try {
                val reqBuilder = Request.Builder()
                    .url(url)
                    .addHeader("Accept", "text/plain, application/json")
                    .addHeader("User-Agent", "VISION-AI-SkillInstaller/4.0")
                if (token.isNotBlank() && url.contains("github")) {
                    reqBuilder.addHeader("Authorization", "Bearer $token")
                }
                client.newCall(reqBuilder.build()).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        lastError = "HTTP ${resp.code} at $url"
                        return@use
                    }
                    val body = resp.body?.string().orEmpty().trim()
                    if (body.length < 10) {
                        lastError = "Empty content at $url"
                        return@use
                    }
                    val skill = if (url.endsWith(".json", ignoreCase = true) || body.startsWith("{")) {
                        parseJsonSkill(body, sourceLabel)
                    } else {
                        parseMarkdownSkill(body, sourceLabel)
                    }
                    SkillRegistry.saveCustomSkill(context, skill)
                    return@withContext Result.success(skill)
                }
            } catch (e: Exception) {
                lastError = e.message ?: "Network error"
            }
        }
        Result.failure(IllegalStateException(lastError))
    }

    private fun normalizeSourceLabel(input: String): String {
        val clean = input
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .trim('/')
        return if (clean.contains("/") && !clean.startsWith("http")) {
            "github:${clean.split('/').take(2).joinToString("/")}"
        } else input
    }

    private fun resolveCandidateUrls(input: String): List<String> {
        if (input.startsWith("https://raw.githubusercontent.com/") ||
            input.endsWith(".json", ignoreCase = true) ||
            input.endsWith(".md", ignoreCase = true)
        ) {
            val raw = input.replace("https://github.com/", "https://raw.githubusercontent.com/")
                .replace("/blob/", "/")
            return listOf(raw)
        }

        val repoPath = input
            .removePrefix("https://github.com/")
            .removePrefix("http://github.com/")
            .removeSuffix(".git")
            .trim('/')
        val parts = repoPath.split('/').filter { it.isNotBlank() }
        if (parts.size < 2) {
            return if (input.startsWith("https://")) listOf(input) else emptyList()
        }
        val ownerRepo = "${parts[0]}/${parts[1]}"
        val branches = listOf("main", "master")
        val filenames = listOf("vision-skill.json", "skill.json", "SKILL.md", "skills/SKILL.md", "README.md")
        return buildList {
            for (b in branches) {
                for (f in filenames) {
                    add("https://raw.githubusercontent.com/$ownerRepo/$b/$f")
                }
            }
        }
    }

    private fun parseJsonSkill(raw: String, source: String): InstalledSkill {
        val json = JSONObject(raw)
        val name = json.optString("name").ifBlank { source.substringAfterLast('/') }
        val id = json.optString("id").ifBlank { name.lowercase().replace(Regex("[^a-z0-9]+"), "_") }
        val desc = json.optString("description", "Imported GitHub skill").take(240)
        val prompt = json.optString("prompt", json.optString("instructions", "")).take(1600)

        val triggers = mutableListOf<String>()
        val tArr = json.optJSONArray("triggers") ?: JSONArray()
        for (i in 0 until tArr.length()) {
            val t = tArr.optString(i).trim().lowercase()
            if (t.isNotEmpty()) triggers.add(t)
        }

        val steps = mutableListOf<SkillActionStep>()
        val sArr = json.optJSONArray("steps") ?: json.optJSONArray("actions") ?: JSONArray()
        for (i in 0 until sArr.length()) {
            val o = sArr.optJSONObject(i) ?: continue
            val act = o.optString("action").trim().lowercase()
            if (act in ALLOWED_ACTIONS) {
                steps.add(SkillActionStep(act, o.optString("target"), o.optString("extra")))
            }
        }

        return InstalledSkill(
            id = id,
            name = name.take(60),
            description = desc,
            source = source,
            triggers = triggers.distinct(),
            promptInstructions = prompt,
            steps = steps,
            enabled = true,
            isBuiltIn = false
        )
    }

    private fun parseMarkdownSkill(markdown: String, source: String): InstalledSkill {
        var name = source.substringAfterLast('/').replace('-', ' ').replace('_', ' ')
        var desc = "Imported SKILL.md instruction module"
        var body = markdown.trim()

        // Parse optional YAML frontmatter (--- ... ---)
        if (body.startsWith("---")) {
            val end = body.indexOf("\n---", 3)
            if (end > 3) {
                val fm = body.substring(3, end)
                body = body.substring(end + 4).trim()
                Regex("(?m)^name:\\s*(.+)$").find(fm)?.let { name = it.groupValues[1].trim().trim('"', '\'') }
                Regex("(?m)^description:\\s*(.+)$").find(fm)?.let { desc = it.groupValues[1].trim().trim('"', '\'') }
            }
        } else {
            Regex("(?m)^#\\s+(.+)$").find(body)?.let { name = it.groupValues[1].trim().take(60) }
        }

        val id = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifEmpty { "gh_skill_${System.currentTimeMillis()}" }
        return InstalledSkill(
            id = id,
            name = name.take(60),
            description = desc.take(240),
            source = source,
            triggers = listOf(name.lowercase().take(24)).filter { it.length >= 3 },
            promptInstructions = body.take(1800),
            steps = emptyList(),
            enabled = true,
            isBuiltIn = false
        )
    }
}
