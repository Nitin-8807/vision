package com.vision.ai.brain

import android.content.Context
import java.io.File

/** APK ke andar wala llama.cpp server; sirf phone ke andar (127.0.0.1). */
object LocalLlm {
    private var process: Process? = null

    fun modelFile(c: Context) = File(c.filesDir, "model.gguf")

    @Synchronized
    fun start(c: Context) {
        if (process?.isAlive == true || !modelFile(c).exists()) return
        val dir = c.applicationInfo.nativeLibraryDir
        runCatching {
            process = ProcessBuilder(
                "$dir/libllamaserver.so", "-m", modelFile(c).absolutePath,
                "--host", "127.0.0.1", "--port", "8080", "-c", "4096", "--reasoning-budget", "0"
            ).apply { environment()["LD_LIBRARY_PATH"] = dir }
                .redirectErrorStream(true)
                .redirectOutput(File(c.filesDir, "llm.log"))
                .start()
        }
    }

    @Synchronized
    fun stop() {
        process?.destroy()
        process = null
    }
}
