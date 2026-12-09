package com.krishna.piko.ui

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

/**
 * Persists the app appearance under SharedPreferences `"piko"`.
 *
 * Today only Light / Mono are supported, mapped to AppCompat night mode so
 * `values/` vs `values-night/` color resources resolve automatically.
 *
 * Future themes beyond these two should stop relying on night-mode alone and
 * switch via explicit Theme.Piko.* styles or ThemeOverlays instead.
 */
object ThemePrefs {
    const val PREFS_NAME = "piko"
    const val KEY_THEME = "theme"

    const val THEME_LIGHT = "light"
    const val THEME_MONO = "mono"

    fun read(context: Context): String {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_THEME, THEME_LIGHT)
            ?: THEME_LIGHT
        return if (raw == THEME_MONO) THEME_MONO else THEME_LIGHT
    }

    fun write(context: Context, theme: String) {
        val value = if (theme == THEME_MONO) THEME_MONO else THEME_LIGHT
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_THEME, value)
            .apply()
        applyNightMode(value)
    }

    /** Apply the saved preference before any activity inflates. */
    fun apply(context: Context) {
        applyNightMode(read(context))
    }

    private fun applyNightMode(theme: String) {
        val mode = if (theme == THEME_MONO) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }
}
