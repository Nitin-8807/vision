package com.vision.ai

import android.app.Application
import com.vision.ai.core.HudThemes
import com.vision.ai.core.VisionPrefs
import com.vision.ai.core.VisionStateHub

class VisionApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        VisionStateHub.setActiveTheme(HudThemes.byId(VisionPrefs.getThemeId(this)))
        VisionStateHub.setWakeWordEnabled(VisionPrefs.isWakeWordEnabled(this))
    }
}
