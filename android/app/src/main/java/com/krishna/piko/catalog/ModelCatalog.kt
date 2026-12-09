package com.krishna.piko.catalog

object ModelCatalog {
    val qwen3_4b = ModelSpec(
        id = "qwen3-4b-q4",
        role = ModelRole.LLM,
        displayName = "Qwen3 4B Instruct Q4",
        url = "https://huggingface.co/Qwen/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
        fileName = "Qwen3-4B-Q4_K_M.gguf",
        fileBytes = 2_497_280_256L,
        runtimeRamMb = 2600,
        supportsTools = true,
        supportsThinking = true,
        // HF LFS oid (sha256) for Qwen/Qwen3-4B-GGUF Qwen3-4B-Q4_K_M.gguf
        sha256 = "7485fe6f11af29433bc51cab58009521f205840f5b4ae3a32fa7f92e8534fdf5",
        archive = false,
    )

    val qwen3_1_7b = ModelSpec(
        id = "qwen3-1.7b-q4",
        role = ModelRole.LLM,
        displayName = "Qwen3 1.7B Instruct Q4",
        url = "https://huggingface.co/unsloth/Qwen3-1.7B-GGUF/resolve/main/Qwen3-1.7B-Q4_K_M.gguf",
        fileName = "Qwen3-1.7B-Q4_K_M.gguf",
        fileBytes = 1_107_409_472L,
        runtimeRamMb = 1500,
        supportsTools = true,
        supportsThinking = true,
        // HF LFS oid (sha256) for unsloth/Qwen3-1.7B-GGUF Qwen3-1.7B-Q4_K_M.gguf
        sha256 = "b139949c5bd74937ad8ed8c8cf3d9ffb1e99c866c823204dc42c0d91fa181897",
        archive = false,
    )

    val qwen25_1_5b = ModelSpec(
        id = "qwen2.5-1.5b-q4",
        role = ModelRole.LLM,
        displayName = "Qwen2.5 1.5B Instruct Q4",
        url = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/qwen2.5-1.5b-instruct-q4_k_m.gguf",
        fileName = "qwen2.5-1.5b-instruct-q4_k_m.gguf",
        fileBytes = 1_117_320_736L,
        runtimeRamMb = 1200,
        supportsTools = true,
        supportsThinking = false,
        // HF LFS oid (sha256) for Qwen/Qwen2.5-1.5B-Instruct-GGUF qwen2.5-1.5b-instruct-q4_k_m.gguf
        sha256 = "6a1a2eb6d15622bf3c96857206351ba97e1af16c30d7a74ee38970e434e9407e",
        archive = false,
    )

    val sherpaEn = ModelSpec(
        id = "sherpa-streaming-en",
        role = ModelRole.STT,
        displayName = "Sherpa streaming recognizer",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-streaming-zipformer-en-20M-2023-02-17.tar.bz2",
        fileName = "sherpa-onnx-streaming-zipformer-en-20M-2023-02-17.tar.bz2",
        fileBytes = 127_887_156L,
        runtimeRamMb = 250,
        supportsTools = false,
        supportsThinking = false,
        sha256 = "",
        archive = true,
    )

    val kokoroEn = ModelSpec(
        id = "kokoro-en",
        role = ModelRole.TTS,
        displayName = "Kokoro English voice",
        url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-en-v0_19.tar.bz2",
        fileName = "kokoro-en-v0_19.tar.bz2",
        fileBytes = 319_625_534L,
        runtimeRamMb = 400,
        supportsTools = false,
        supportsThinking = false,
        sha256 = "",
        archive = true,
    )

    val brains = listOf(qwen3_4b, qwen3_1_7b, qwen25_1_5b)
    val all = listOf(qwen3_4b, qwen3_1_7b, qwen25_1_5b, sherpaEn, kokoroEn)

    fun byId(id: String): ModelSpec? = all.find { it.id == id }
}
