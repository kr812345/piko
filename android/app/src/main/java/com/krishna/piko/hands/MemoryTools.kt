package com.krishna.piko.hands

import com.krishna.piko.memory.AgentMemory
import org.json.JSONObject

class RememberTool(private val memory: AgentMemory) : Tool {
    override val name = "remember"
    override fun schema() = functionSchema(
        name,
        "Save a short useful fact to local memory for later. Keep it under one sentence.",
        objectSchema(
            JSONObject().put("text", stringProp("The fact to remember")),
            listOf("text"),
        ),
    )

    override fun run(args: JSONObject): String = memory.remember(args.optString("text"))
}

class RecallTool(private val memory: AgentMemory) : Tool {
    override val name = "recall"
    override fun schema() = functionSchema(
        name,
        "Read local memory. Optional query filters matching facts.",
        objectSchema(
            JSONObject().put("query", stringProp("Optional search text")),
        ),
    )

    override fun run(args: JSONObject): String = memory.recall(args.optString("query"))
}

class ForgetTool(private val memory: AgentMemory) : Tool {
    override val name = "forget"
    override fun schema() = functionSchema(
        name,
        "Delete matching facts from local memory.",
        objectSchema(
            JSONObject().put("text", stringProp("Text or id to forget")),
            listOf("text"),
        ),
    )

    override fun run(args: JSONObject): String = memory.forget(args.optString("text"))
}
