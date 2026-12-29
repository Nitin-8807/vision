# VISION AI (`com.vision.ai`) — Autonomous Hybrid Android JARVIS Core

Production-ready native Android AI assistant built in **Kotlin + Jetpack Compose** with **Gradle Kotlin DSL**, compiling cleanly via **GitHub Actions** into `app-debug.apk`.

## Merged Open-Source Architectures
- **Screen Vision & UI Grounding** (`opensky` / `OpenGUI` pattern): `VisionAccessibilityService.kt` extracts compact Accessibility XML trees with bounding boxes, text, contentDesc, clickable/editable flags, and password/banking guards + Android 11+ `takeScreenshot()`.
- **Low-Latency Voice & Barge-In** (`freefall` / Pipecat pattern): `VisionVoicePipeline.kt` interrupts TTS immediately when speaking/tapping, streams actions in parallel, prefers offline STT when disconnected, and syncs live RMS amplitude to the 3D hologram.
- **Offline Hyper-Realistic Neural Voice** (`Sherpa-ONNX v2.0.4` + `Supertonic 3 INT8`): `OfflineNeuralTtsManager.kt` offers one-tap ~123 MB download for 24 kHz Hindi/English neural speech across 10 studio voices (M2 Deep JARVIS default).
- **Autonomous ReAct Agent Loop** (`AppAgent` pattern): `VisionAgentEngine.kt` executes `Observe → Think → Act → Verify → Self-Correct` (max 12 steps, cancellable, strict JSON schema, never blindly claims "Done" on failure).
- **Self-Healing Hybrid Brain Router** (`unblind` pattern): `HybridBrainRouter.kt` monitors network state via `ConnectivityManager` and routes `Gemini 2.5 Flash` → `OpenAI-Compat Cloud` → `Local VLM (http://127.0.0.1:8080/v1/chat/completions)` → `Offline Rule Engine`.
- **Modular Skill Registry & GitHub Skill Installer** (`OpenUltron` / `OpenJarvis` pattern): `SkillRegistry.kt` + `GitHubSkillInstaller.kt` let you install declarative JSON skills (`vision-skill.json` / `skill.json`) or `SKILL.md` instruction modules directly from any public GitHub repo (`owner/repo`) or raw URL—no arbitrary code execution.
- **Local Semantic File Search** (`xiaoyaosearch` pattern): `LocalFileSearch.kt` indexes `MediaStore` + Downloads/Documents for voice queries like `"find resume pdf"`.
- **Play Services-Style Persistence & Deep OS Control**: `VisionForegroundService.kt` (`START_STICKY`, `specialUse|microphone`), `BootReceiver.kt`, `ProactiveTriggerEngine.kt`, `SystemShellExecutor.kt` (`Root su` → `Shizuku API` → standard Android Intents), plus `magisk-module/`.
- **Live 3D Holographic Compose HUD** (`Duix-Avatar` + `OpenJarvis` + `OpenUltron` 7-color themes): `HologramOrbCanvas.kt` + 4-tab `VisionDashboardScreen.kt`.

## GitHub Skill Manifest Example (`vision-skill.json`)
```json
{
  "id": "study_mode",
  "name": "Study Mode",
  "description": "Mute media, dim brightness, and open Notes.",
  "triggers": ["study mode", "padhai mode"],
  "prompt": "Keep answers concise and academic.",
  "steps": [
    { "action": "set_volume", "target": "0" },
    { "action": "brightness", "target": "45" },
    { "action": "open_app", "target": "Notes" }
  ]
}
```

## Build via GitHub Actions
Push this project to GitHub (`main` or `master`). `.github/workflows/build.yml` runs on `ubuntu-latest` with JDK 17 + Gradle 8.8, caches `sherpa-onnx-2.0.4.aar`, and uploads **`VISION-AI-Debug-APK`** (`app-debug.apk`).

## Optional Magisk / KernelSU Module
Place the compiled `app-debug.apk` at `magisk-module/system/priv-app/VisionAI/VisionAI.apk`, zip the contents of `magisk-module/`, and flash in Magisk/KernelSU for privileged `/system/priv-app/` persistence.
