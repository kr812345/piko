package com.krishna.piko.brain

import com.krishna.piko.loop.Message
import com.krishna.piko.loop.Reply
import org.json.JSONArray

interface LlmProvider {
    suspend fun reply(
        messages: List<Message>,
        tools: JSONArray,
        think: Boolean,
        maxTokens: Int,
    ): Reply

    fun close() {}
}
