package com.krishna.piko.ui

import android.content.Context

/**
 * On-phone llama.cpp versus a Groq model. The Groq key is typed by the user
 * and stored in the private "piko" prefs. It is never baked into the app.
 */
object BrainModePrefs {
    const val MODE_DEVICE = "device"
    const val MODE_GROQ = "groq"
    const val GROQ_ENDPOINT = "https://api.groq.com/openai/v1"
    const val GROQ_MODEL = "openai/gpt-oss-120b"

    private const val KEY_MODE = "brain_mode"
    private const val KEY_GROQ = "groq_api_key"

    fun usesGroq(context: Context): Boolean = readMode(context) == MODE_GROQ

    fun readMode(context: Context): String {
        val raw = prefs(context).getString(KEY_MODE, MODE_DEVICE) ?: MODE_DEVICE
        return if (raw == MODE_GROQ) MODE_GROQ else MODE_DEVICE
    }

    fun writeMode(context: Context, mode: String) {
        prefs(context).edit()
            .putString(KEY_MODE, if (mode == MODE_GROQ) MODE_GROQ else MODE_DEVICE)
            .apply()
    }

    fun apiKey(context: Context): String {
        return prefs(context).getString(KEY_GROQ, "").orEmpty().trim()
    }

    fun hasKey(context: Context): Boolean = apiKey(context).isNotEmpty()

    fun writeKey(context: Context, key: String) {
        prefs(context).edit().putString(KEY_GROQ, key.trim()).apply()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(ThemePrefs.PREFS_NAME, Context.MODE_PRIVATE)
}
