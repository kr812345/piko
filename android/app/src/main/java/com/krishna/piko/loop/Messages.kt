package com.krishna.piko.loop

import org.json.JSONArray
import org.json.JSONObject

data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

data class Message(
    val role: String,
    val content: String? = null,
    val toolCalls: List<ToolCall>? = null,
    val toolName: String? = null,
    val toolCallId: String? = null,
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
        obj.put("role", role)
        if (content != null) obj.put("content", content)
        if (toolName != null) obj.put("name", toolName)
        if (toolCallId != null) obj.put("tool_call_id", toolCallId)
        if (toolCalls != null) {
            val calls = JSONArray()
            for (call in toolCalls) {
                calls.put(
                    JSONObject()
                        .put("id", call.id)
                        .put("type", "function")
                        .put(
                            "function",
                            JSONObject()
                                .put("name", call.name)
                                .put("arguments", call.arguments),
                        ),
                )
            }
            obj.put("tool_calls", calls)
        }
        return obj
    }
}

fun messagesJson(messages: List<Message>): String {
    val array = JSONArray()
    messages.forEach { array.put(it.toJson()) }
    return array.toString()
}
