package com.krishna.piko.brain

object LlamaNative {
    init {
        System.loadLibrary("piko-llama")
    }

    external fun load(path: String, nCtx: Int, nThreads: Int): Long

    external fun generate(
        handle: Long,
        messagesJson: String,
        toolsJson: String,
        maxTokens: Int,
        think: Boolean,
    ): String

    external fun free(handle: Long)
}
