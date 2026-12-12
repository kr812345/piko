package com.krishna.piko.memory

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Saved chats on disk. One JSONL transcript per chat, plus an index.
 * The first launch moves the old single [ChatHistory.FILE_NAME] into a chat.
 */
class ChatLibrary(private val filesDir: File) {
    data class Summary(
        val id: String,
        val title: String,
        val updatedAt: Long,
    )

    fun summaries(): List<Summary> {
        migrateLegacy()
        return readIndex().sortedByDescending { it.updatedAt }
    }

    fun load(id: String): List<ChatHistory.Bubble> = ChatHistory(fileFor(id)).load()

    fun save(id: String, messages: List<ChatHistory.Bubble>) {
        migrateLegacy()
        ChatHistory(fileFor(id)).replaceAll(messages)
        val updated = messages.lastOrNull()?.timestamp ?: System.currentTimeMillis()
        val summary = Summary(id, titleFor(messages), updated)
        val index = readIndex().toMutableList()
        val existing = index.indexOfFirst { it.id == id }
        if (existing >= 0) index[existing] = summary else index.add(summary)
        writeIndex(index)
    }

    fun create(now: Long = System.currentTimeMillis()): Summary {
        migrateLegacy()
        val summary = Summary(UUID.randomUUID().toString(), NEW_TITLE, now)
        writeIndex(readIndex() + summary)
        return summary
    }

    fun delete(id: String) {
        fileFor(id).delete()
        writeIndex(readIndex().filter { it.id != id })
    }

    fun migrateLegacy() {
        val legacy = File(filesDir, ChatHistory.FILE_NAME)
        if (!legacy.isFile) return
        val bubbles = ChatHistory(legacy).load()
        if (bubbles.isNotEmpty()) {
            val id = UUID.randomUUID().toString()
            ChatHistory(fileFor(id)).replaceAll(bubbles)
            val summary = Summary(
                id,
                titleFor(bubbles),
                bubbles.lastOrNull()?.timestamp ?: legacy.lastModified(),
            )
            writeIndex(readIndex() + summary)
        }
        legacy.delete()
    }

    private fun titleFor(messages: List<ChatHistory.Bubble>): String {
        val first = messages.firstOrNull { it.role == "you" }?.text?.trim().orEmpty()
        if (first.isEmpty()) return NEW_TITLE
        val oneLine = first.replace(Regex("\\s+"), " ")
        return if (oneLine.length <= TITLE_LIMIT) oneLine else oneLine.take(TITLE_LIMIT - 1).trimEnd() + "..."
    }

    private fun fileFor(id: String): File {
        val safe = id.filter { it.isLetterOrDigit() || it == '-' }
        return File(dir(), "$safe.jsonl")
    }

    private fun dir(): File = File(filesDir, DIR_NAME)

    private fun readIndex(): List<Summary> {
        val file = File(dir(), INDEX_NAME)
        if (!file.isFile) return emptyList()
        return try {
            val array = JSONArray(file.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.optJSONObject(i) ?: continue
                    val id = obj.optString("id").trim()
                    if (id.isEmpty()) continue
                    add(
                        Summary(
                            id = id,
                            title = obj.optString("title").ifBlank { NEW_TITLE },
                            updatedAt = obj.optLong("updatedAt", 0L),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeIndex(entries: List<Summary>) {
        val folder = dir()
        folder.mkdirs()
        val array = JSONArray()
        for (entry in entries) {
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("title", entry.title)
                    .put("updatedAt", entry.updatedAt),
            )
        }
        File(folder, INDEX_NAME).writeText(array.toString())
    }

    companion object {
        const val DIR_NAME = "chats"
        const val NEW_TITLE = "New chat"
        private const val INDEX_NAME = "index.json"
        private const val TITLE_LIMIT = 42
    }
}
