package com.krishna.piko

import android.app.Application
import com.krishna.piko.ui.ThemePrefs

class PikoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Apply before any Activity setContentView so night colors resolve correctly.
        ThemePrefs.apply(this)
    }
}
