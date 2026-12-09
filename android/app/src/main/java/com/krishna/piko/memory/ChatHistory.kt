package com.krishna.piko.memory

import org.json.JSONObject
import java.io.File

/**
 * Durable local chat transcript for the home UI.
 * JSONL under filesDir — survives process death and app minimize.
 */
class ChatHistory(
    private val file: File,
    private val maxMessages: Int = DEFAULT_MAX_MESSAGES,
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
) {
    data class Bubble(
        val role: String,
        val text: String,
        val timestamp: Long,
    )

    fun load(): List<Bubble> {
        if (!file.isFile) return emptyList()
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .mapNotNull { parse(it) }
    }

    fun hasMessages(): Boolean = load().isNotEmpty()

    fun append(role: String, text: String, timestamp: Long = System.currentTimeMillis()) {
        val cleanRole = role.trim().lowercase()
        val cleanText = text.trim()
        if (cleanRole.isEmpty() || cleanText.isEmpty()) return
        if (cleanRole == "typing" || cleanRole == "loader") return
        val next = load().toMutableList()
        next.add(Bubble(cleanRole, cleanText.take(MAX_TEXT_CHARS), timestamp))
        writeCapped(next)
    }

    fun replaceAll(bubbles: List<Bubble>) {
        writeCapped(bubbles)
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    private fun writeCapped(bubbles: List<Bubble>) {
        var entries = bubbles
            .filter { it.role == "you" || it.role == "piko" }
            .filter { it.text.isNotBlank() }
            .takeLast(maxMessages)
            .toMutableList()
        var encoded = encode(entries)
        while (encoded.toByteArray(Charsets.UTF_8).size > maxBytes && entries.isNotEmpty()) {
            entries.removeAt(0)
            encoded = encode(entries)
        }
        file.parentFile?.mkdirs()
        if (entries.isEmpty()) {
            file.delete()
            return
        }
        file.writeText(encoded)
    }

    private fun encode(entries: List<Bubble>): String {
        return entries.joinToString("\n") { bubble ->
            JSONObject()
                .put("role", bubble.role)
                .put("text", bubble.text)
                .put("ts", bubble.timestamp)
                .toString()
        } + "\n"
    }

    private fun parse(line: String): Bubble? {
        return try {
            val obj = JSONObject(line)
            val role = obj.optString("role").trim().lowercase()
            val text = obj.optString("text").trim()
            val ts = obj.optLong("ts", 0L)
            Bubble(role, text, ts).takeIf {
                (role == "you" || role == "piko") && text.isNotBlank()
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val FILE_NAME = "chat_history.jsonl"
        const val DEFAULT_MAX_MESSAGES = 200
        const val DEFAULT_MAX_BYTES = 256 * 1024
        private const val MAX_TEXT_CHARS = 4000

        fun default(filesDir: File): ChatHistory {
            return ChatHistory(File(filesDir, FILE_NAME))
        }
    }
}
