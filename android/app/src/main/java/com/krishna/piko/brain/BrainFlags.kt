package com.krishna.piko.brain

object BrainFlags {
    /**
     * A debug build can point the brain at host Ollama.
     * Release builds ignore this flag. It stays off.
     */
    const val USE_REMOTE = false
    const val REMOTE_ENDPOINT = "http://10.0.2.2:11434/v1"
    const val REMOTE_MODEL = "qwen3:4b"
}
