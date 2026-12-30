package com.vision.ai.ui
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.vision.ai.brain.HybridBrainRouter
import com.vision.ai.core.VisionStateHub
import com.vision.ai.voice.VisionVoicePipeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream

class CameraCaptureActivity : ComponentActivity() {
    private val camL = registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            val sc = if (bmp.width > 720) Bitmap.createScaledBitmap(bmp, 720, (bmp.height * 720 / bmp.width).coerceAtLeast(1), true) else bmp
            val out = ByteArrayOutputStream(); sc.compress(Bitmap.CompressFormat.JPEG, 70, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            VisionStateHub.setLastResponse("Analyzing camera capture...")
            CoroutineScope(Dispatchers.Main).launch {
                val res = HybridBrainRouter.askStructured(
                    applicationContext,
                    "Describe or solve what you see in this photo concisely in natural Hinglish.",
                    "Return JSON: {\"action\":\"finish\",\"params\":{\"message\":\"your concise Hinglish answer\"}}",
                    screenshotBase64 = b64
                )
                val msg = res.json.optJSONObject("params")?.optString("message").orEmpty().ifBlank { "Image analyzed." }
                VisionStateHub.setLastResponse(msg)
                VisionVoicePipeline.speak(applicationContext, msg)
            }
        }
        finish()
    }
    private val permL = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) camL.launch(null) else { Toast.makeText(this, "Camera permission denied", Toast.LENGTH_SHORT).show(); finish() }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) try { camL.launch(null) } catch (_: Exception) { finish() }
        else permL.launch(Manifest.permission.CAMERA)
    }
}