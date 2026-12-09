package com.krishna.piko.mouth

interface TtsProvider {
    suspend fun speak(text: String)
    fun close() {}
}
