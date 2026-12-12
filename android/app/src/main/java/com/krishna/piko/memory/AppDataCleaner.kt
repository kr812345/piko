package com.krishna.piko.memory

import android.content.Context
import java.io.File

object AppDataCleaner {
    /**
     * Clears local notes, chat history, agent memory, caches, and temp files.
     * Does not delete downloaded model weights (use model delete for that).
     */
    fun wipeLocalData(context: Context): String {
        val files = context.filesDir
        var removed = 0
        removed += deleteQuiet(File(files, "notes.txt"))
        removed += deleteQuiet(File(files, ChatHistory.FILE_NAME))
        removed += deleteQuiet(File(files, ChatLibrary.DIR_NAME))
        removed += deleteQuiet(File(files, "agent_memory.jsonl"))
        removed += deleteQuiet(File(files, "models/debug-74e6e2.ndjson"))
        context.cacheDir.listFiles()?.forEach { removed += deleteQuiet(it) }
        context.codeCacheDir.listFiles()?.forEach { removed += deleteQuiet(it) }
        context.getSharedPreferences("piko", Context.MODE_PRIVATE).edit().clear().apply()
        return if (removed > 0) "Cleared local data." else "Nothing to clear."
    }

    private fun deleteQuiet(file: File): Int {
        if (!file.exists()) return 0
        return if (file.isDirectory) {
            val ok = file.deleteRecursively()
            if (ok) 1 else 0
        } else {
            if (file.delete()) 1 else 0
        }
    }
}
