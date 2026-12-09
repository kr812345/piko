package com.krishna.piko.hands

import android.content.Context
import com.krishna.piko.memory.AgentMemory
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ToolRegistry(
    context: Context,
    memory: AgentMemory = AgentMemory.default(context.filesDir),
) {
    // Keep Activity context when available so dial/message can request READ_CONTACTS.
    private val tools: List<Tool> = listOf(
        ClockTool(),
        NoteTool(File(context.filesDir, "notes.txt"), "note", "Append one line to the local note list.", true),
        NoteTool(File(context.filesDir, "notes.txt"), "list_notes", "Read the local note list.", false),
        NoteTool(File(context.filesDir, "notes.txt"), "complete_note", "Mark a matching note done.", true),
        NoteTool(File(context.filesDir, "notes.txt"), "delete_note", "Delete a matching note.", true),
        RememberTool(memory),
        RecallTool(memory),
        ForgetTool(memory),
        DateMathTool(),
        CalculateTool(),
        DeviceStatusTool(context.applicationContext),
        AlarmTool(context.applicationContext),
        TimerTool(context.applicationContext),
        FlashlightTool(context.applicationContext),
        VolumeTool(context.applicationContext),
        BrightnessTool(context.applicationContext),
        OpenAppTool(context.applicationContext),
        PlayAudioTool(context.applicationContext),
        DialTool(context),
        MessageTool(context),
    )

    fun schemas(): JSONArray {
        val array = JSONArray()
        tools.forEach { array.put(it.schema()) }
        return array
    }

    fun run(name: String, args: JSONObject): String {
        val tool = tools.firstOrNull { it.name == name } ?: return "unknown tool: $name"
        return try {
            tool.run(args)
        } catch (error: Exception) {
            error.message ?: "the tool failed"
        }
    }
}

interface Tool {
    val name: String
    fun schema(): JSONObject
    fun run(args: JSONObject): String
}

fun functionSchema(name: String, description: String, parameters: JSONObject): JSONObject {
    return JSONObject()
        .put("type", "function")
        .put(
            "function",
            JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", parameters),
        )
}

fun objectSchema(properties: JSONObject, required: List<String> = emptyList()): JSONObject {
    return JSONObject()
        .put("type", "object")
        .put("properties", properties)
        .put("required", JSONArray(required))
}

fun stringProp(description: String): JSONObject {
    return JSONObject().put("type", "string").put("description", description)
}

fun intProp(description: String): JSONObject {
    return JSONObject().put("type", "integer").put("description", description)
}

fun boolProp(description: String): JSONObject {
    return JSONObject().put("type", "boolean").put("description", description)
}
