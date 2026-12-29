package com.vision.ai

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import com.vision.ai.brain.LocalLlm
import kotlin.concurrent.thread

/** GGUF model file chuno; app apne andar copy karke chalu karta hai. */
class ModelImportActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*"), 1)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        val uri = data?.data ?: return finish()
        val app = applicationContext
        Toast.makeText(app, "Model copy ho raha hai, ruk jaiye", Toast.LENGTH_LONG).show()
        thread {
            val ok = runCatching {
                val tmp = java.io.File(app.filesDir, "model.tmp")
                app.contentResolver.openInputStream(uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
                LocalLlm.stop()
                check(tmp.renameTo(LocalLlm.modelFile(app)))
                LocalLlm.start(app)
            }.isSuccess
            runOnUiThread { Toast.makeText(app, if (ok) "Model ready" else "Model copy fail", Toast.LENGTH_LONG).show() }
        }
        finish()
    }
}
