package com.krishna.piko.loop

import org.json.JSONObject

data class ToolRequest(
    val name: String,
    val arguments: JSONObject,
)

data class Reply(
    val text: String,
    val tool: ToolRequest?,
) {
    companion object {
        fun fromJson(raw: String): Reply {
            val obj = JSONObject(raw)
            if (obj.has("error") && !obj.isNull("error")) {
                error(obj.getString("error"))
            }
            val text = obj.optString("text")
            if (!obj.has("tool") || obj.isNull("tool")) {
                return Reply(text, null)
            }
            val arguments = when (val value = obj.opt("arguments")) {
                is JSONObject -> value
                is String -> if (value.isBlank()) JSONObject() else JSONObject(value)
                else -> JSONObject()
            }
            return Reply(text, ToolRequest(obj.getString("tool"), arguments))
        }
    }
}
