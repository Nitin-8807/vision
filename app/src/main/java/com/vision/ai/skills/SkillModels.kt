package com.vision.ai.skills

data class SkillActionStep(
    val action: String,
    val target: String = "",
    val extra: String = ""
)

/**
 * Declarative skill compatible with both VISION JSON skill manifests
 * and open-source GitHub SKILL.md (frontmatter + instruction) repos.
 */
data class InstalledSkill(
    val id: String,
    val name: String,
    val description: String,
    val source: String, // "builtin", "github:<owner/repo>", or URL
    val triggers: List<String> = emptyList(),
    val promptInstructions: String = "",
    val steps: List<SkillActionStep> = emptyList(),
    val enabled: Boolean = true,
    val isBuiltIn: Boolean = false
)

data class FileSearchResult(
    val name: String,
    val path: String,
    val mimeType: String,
    val sizeBytes: Long,
    val score: Int
)
