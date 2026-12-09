package com.krishna.piko.profile

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.StatFs
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech

object DeviceProbe {
    fun read(context: Context): DeviceProfile {
        val activity = context.getSystemService(ActivityManager::class.java)
        val memory = ActivityManager.MemoryInfo()
        activity.getMemoryInfo(memory)
        val stats = StatFs(context.filesDir.absolutePath)
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
        val vulkan = context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION)
        val onDeviceStt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        } else {
            SpeechRecognizer.isRecognitionAvailable(context)
        }
        val tts = context.packageManager.queryIntentServices(
            Intent(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE),
            0,
        )
        return DeviceProfile(
            totalRamMb = (memory.totalMem / (1024 * 1024)).toInt(),
            availRamMb = (memory.availMem / (1024 * 1024)).toInt(),
            freeStorageMb = stats.availableBytes / (1024 * 1024),
            abi = abi,
            lowRamDevice = activity.isLowRamDevice,
            vulkan = vulkan,
            onDeviceStt = onDeviceStt,
            androidTts = tts.isNotEmpty(),
        )
    }
}
