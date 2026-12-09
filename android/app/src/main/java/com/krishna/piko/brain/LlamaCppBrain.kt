package com.krishna.piko.brain

import com.krishna.piko.loop.Message
import com.krishna.piko.loop.Reply
import com.krishna.piko.loop.messagesJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray

class LlamaCppBrain : LlmProvider {
    @Volatile
    private var handle: Long = 0L

    val loaded: Boolean
        get() = handle != 0L

    suspend fun load(path: String, threads: Int) = withContext(Dispatchers.Default) {
        val next = LlamaNative.load(path, 2048, threads)
        if (next == 0L) error("llama.cpp did not load the model")
        val previous = handle
        handle = next
        if (previous != 0L && previous != next) {
            LlamaNative.free(previous)
        }
    }

    override suspend fun reply(
        messages: List<Message>,
        tools: JSONArray,
        think: Boolean,
        maxTokens: Int,
    ): Reply = withContext(Dispatchers.Default) {
        val current = handle
        if (current == 0L) error("The on-device brain is not loaded")
        val raw = LlamaNative.generate(
            current,
            messagesJson(messages),
            tools.toString(),
            maxTokens,
            think,
        )
        Reply.fromJson(raw)
    }

    fun unload() {
        val current = handle
        handle = 0L
        if (current != 0L) LlamaNative.free(current)
    }

    override fun close() {
        unload()
    }
}
