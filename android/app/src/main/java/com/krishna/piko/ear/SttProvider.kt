package com.krishna.piko.ear

interface SttProvider {
    suspend fun listen(): String
    suspend fun transcribe(pcm: ShortArray, sampleRate: Int): String
    fun close() {}
}
