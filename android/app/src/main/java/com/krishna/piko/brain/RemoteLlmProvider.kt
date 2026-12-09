package com.krishna.piko.brain

import com.krishna.piko.loop.Message
import com.krishna.piko.loop.Reply
import com.krishna.piko.loop.ToolArguments
import com.krishna.piko.loop.ToolRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * OpenAI-style chat completions. Not selected unless [BrainFlags.USE_REMOTE] is on
 * and the build is a debug build.
 */
class RemoteLlmProvider(
    private val endpoint: String,
    private val model: String,
) : LlmProvider {
    override suspend fun reply(
        messages: List<Message>,
        tools: JSONArray,
        think: Boolean,
        maxTokens: Int,
    ): Reply = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().apply { messages.forEach { put(it.toJson()) } })
            .put("tools", tools)
            .put("temperature", 0.3)
            .put("max_tokens", maxTokens)
            .put(
                "chat_template_kwargs",
                JSONObject().put("enable_thinking", think),
            )
        val connection = URL(endpoint.trimEnd('/') + "/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15_000
            connection.readTimeout = 120_000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toString().toByteArray()) }
            val status = connection.responseCode
            val text = (if (status in 200..299) connection.inputStream else connection.errorStream)
                ?.bufferedReader()
                ?.use { it.readText() }
                .orEmpty()
            if (status !in 200..299) error("Remote brain error ($status) ${text.take(240)}")
            parseCompletion(text)
        } finally {
            connection.disconnect()
        }
    }

    private fun parseCompletion(raw: String): Reply {
        val message = JSONObject(raw)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
        val text = message.optString("content")
        val calls = message.optJSONArray("tool_calls") ?: return Reply(text, null)
        if (calls.length() == 0) return Reply(text, null)
        val function = calls.getJSONObject(0).getJSONObject("function")
        val arguments = function.optString("arguments")
        val args = ToolArguments.parse(arguments)
        return Reply(text, ToolRequest(function.getString("name"), args))
    }
}
