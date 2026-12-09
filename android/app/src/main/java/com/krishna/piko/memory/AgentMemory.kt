package com.krishna.piko.memory

import org.json.JSONObject
import java.io.File

/**
 * Small capped local memory for the on-device agent.
 * Stores short facts the model can save/recall later.
 */
class AgentMemory(
    private val file: File,
    private val maxBytes: Int = DEFAULT_MAX_BYTES,
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
) {
    data class Entry(
        val id: String,
        val text: String,
        val createdAt: Long,
    )

    fun list(): List<Entry> = read().mapNotNull { parse(it) }

    fun usageBytes(): Long = if (file.isFile) file.length() else 0L

    fun maxBytes(): Int = maxBytes

    fun remember(text: String): String {
        val clean = text.trim().replace("\n", " ").take(MAX_ENTRY_CHARS)
        if (clean.isEmpty()) return "memory needs text"
        if (clean.length < 3) return "that memory is too short"
        val entries = list().toMutableList()
        if (entries.any { it.text.equals(clean, ignoreCase = true) }) {
            return "already remembered"
        }
        entries.add(
            Entry(
                id = "m${System.currentTimeMillis().toString(36)}",
                text = clean,
                createdAt = System.currentTimeMillis(),
            ),
        )
        while (entries.size > maxEntries) {
            entries.removeAt(0)
        }
        var encoded = encode(entries)
        while (encoded.toByteArray(Charsets.UTF_8).size > maxBytes && entries.isNotEmpty()) {
            entries.removeAt(0)
            encoded = encode(entries)
        }
        if (encoded.toByteArray(Charsets.UTF_8).size > maxBytes) {
            return "memory is full"
        }
        file.parentFile?.mkdirs()
        file.writeText(encoded)
        return "saved"
    }

    fun recall(query: String = ""): String {
        val entries = list()
        if (entries.isEmpty()) return "memory is empty"
        val needle = query.trim()
        val hits = if (needle.isEmpty()) {
            entries.takeLast(12)
        } else {
            entries.filter { it.text.contains(needle, ignoreCase = true) }.takeLast(12)
        }
        if (hits.isEmpty()) return "nothing matched"
        return hits.joinToString("\n") { "• ${it.text}" }
    }

    fun forget(query: String): String {
        val needle = query.trim()
        if (needle.isEmpty()) return "needs text to forget"
        val entries = list().toMutableList()
        val before = entries.size
        entries.removeAll { it.text.contains(needle, ignoreCase = true) || it.id == needle }
        if (entries.size == before) return "no matching memory"
        writeAll(entries)
        return "forgotten"
    }

    fun clear() {
        if (file.exists()) file.delete()
    }

    private fun writeAll(entries: List<Entry>) {
        file.parentFile?.mkdirs()
        if (entries.isEmpty()) {
            file.delete()
            return
        }
        file.writeText(encode(entries))
    }

    private fun read(): List<String> {
        if (!file.isFile) return emptyList()
        return file.readLines().map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun encode(entries: List<Entry>): String {
        return entries.joinToString("\n") { entry ->
            JSONObject()
                .put("id", entry.id)
                .put("text", entry.text)
                .put("ts", entry.createdAt)
                .toString()
        } + if (entries.isEmpty()) "" else "\n"
    }

    private fun parse(line: String): Entry? {
        return try {
            val obj = JSONObject(line)
            Entry(
                id = obj.optString("id"),
                text = obj.optString("text").trim(),
                createdAt = obj.optLong("ts"),
            ).takeIf { it.id.isNotBlank() && it.text.isNotBlank() }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val DEFAULT_MAX_BYTES = 128 * 1024
        const val DEFAULT_MAX_ENTRIES = 80
        private const val MAX_ENTRY_CHARS = 280

        fun default(filesDir: File): AgentMemory {
            return AgentMemory(File(filesDir, "agent_memory.jsonl"))
        }
    }
}
