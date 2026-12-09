package com.krishna.piko.catalog

enum class ModelRole {
    LLM,
    STT,
    TTS,
}

data class ModelSpec(
    val id: String,
    val role: ModelRole,
    val displayName: String,
    val url: String,
    val fileName: String,
    val fileBytes: Long,
    val runtimeRamMb: Int,
    val supportsTools: Boolean,
    val supportsThinking: Boolean,
    val sha256: String,
    val archive: Boolean,
)
