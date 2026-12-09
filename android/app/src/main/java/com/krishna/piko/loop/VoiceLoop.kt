package com.krishna.piko.loop

import com.krishna.piko.brain.LlmProvider
import com.krishna.piko.hands.ToolRegistry

class VoiceLoop(
    private val brain: LlmProvider,
    private val hands: ToolRegistry,
) {
    /**
     * @param prior short UI history of user/assistant turns (role "you"/"piko" or
     * "user"/"assistant"), excluding the current [user] message. Keeps tool calling
     * as a fresh single-tool turn after context.
     */
    suspend fun turn(
        user: String,
        prior: List<Pair<String, String>> = emptyList(),
    ): String {
        val tools = hands.schemas()
        val messages = mutableListOf(Message(role = "system", content = SYSTEM))
        for ((role, text) in prior.takeLast(CONTEXT_TURNS)) {
            val clean = text.trim()
            if (clean.isEmpty()) continue
            val mapped = when (role.lowercase()) {
                "you", "user" -> "user"
                "piko", "assistant" -> "assistant"
                else -> continue
            }
            messages += Message(role = mapped, content = clean.take(CONTEXT_CHARS))
        }
        messages += Message(role = "user", content = user)
        val first = brain.reply(messages, tools, think = true, maxTokens = 256)
        val call = first.tool ?: return first.text.ifBlank { "I have nothing to say." }
        val result = hands.run(call.name, call.arguments)
        messages += Message(
            role = "assistant",
            content = first.text,
            toolCalls = listOf(
                ToolCall(
                    id = "call-1",
                    name = call.name,
                    arguments = call.arguments.toString(),
                ),
            ),
        )
        messages += Message(
            role = "tool",
            content = result,
            toolName = call.name,
            toolCallId = "call-1",
        )
        val second = brain.reply(messages, tools, think = false, maxTokens = 160)
        return second.text.ifBlank { result }
    }

    companion object {
        private const val CONTEXT_TURNS = 8
        private const val CONTEXT_CHARS = 400

        private val SYSTEM = """
            You are piko, a local assistant on this phone.
            Reply in one or two short sentences. Be calm and concrete. No filler.
            Call a tool only when it is required. Call at most one tool.
            Use remember for durable facts the user wants kept. Use recall before guessing stored facts. Use forget when asked to erase a memory.
            For phone calls use dial (opens the dialer; user confirms). For texts use message (opens SMS composer; user sends).
            Tools: clock, note, list_notes, complete_note, delete_note, remember, recall, forget, date_math, calculate, device_status, alarm, timer, flashlight, volume, brightness, open_app, play_audio, dial, message.
        """.trimIndent()
    }
}
