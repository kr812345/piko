package com.krishna.piko.ui

import android.content.Context
import com.krishna.piko.memory.ChatLibrary

object ChatPrefs {
    private const val KEY_ACTIVE = "active_chat_id"

    fun read(context: Context): String? {
        val id = context.getSharedPreferences(ThemePrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ACTIVE, null)
            ?.trim()
            .orEmpty()
        return id.ifEmpty { null }
    }

    fun write(context: Context, id: String) {
        context.getSharedPreferences(ThemePrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ACTIVE, id)
            .apply()
    }

    /** Opens a fresh chat, or stays on the current one when it is already empty. */
    fun startNew(context: Context): String {
        val library = ChatLibrary(context.filesDir)
        val active = read(context)
        if (active != null && library.summaries().any { it.id == active } && library.load(active).isEmpty()) {
            return active
        }
        val created = library.create()
        write(context, created.id)
        return created.id
    }
}
