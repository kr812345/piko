package com.krishna.piko.mouth

import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class KokoroTts(modelDir: File) : TtsProvider {
    private val tts: OfflineTts

    init {
        val model = find(modelDir) { it.endsWith(".onnx") }
        val voices = find(modelDir) { it == "voices.bin" }
        val tokens = find(modelDir) { it == "tokens.txt" }
        val dataDir = modelDir.walkTopDown().firstOrNull { it.isDirectory && it.name == "espeak-ng-data" }
            ?: error("Kokoro is missing espeak-ng-data")
        val config = OfflineTtsConfig()
        config.model.kokoro.model = model.absolutePath
        config.model.kokoro.voices = voices.absolutePath
        config.model.kokoro.tokens = tokens.absolutePath
        config.model.kokoro.dataDir = dataDir.absolutePath
        config.model.numThreads = 2
        config.model.debug = false
        tts = OfflineTts(null as AssetManager, config)
    }

    override suspend fun speak(text: String) = withContext(Dispatchers.Default) {
        if (text.isBlank()) return@withContext
        val audio = tts.generate(text, 0, 1.0f)
        val samples = audio.samples
        if (samples.isEmpty()) return@withContext
        val pcm = ShortArray(samples.size) { index ->
            (samples[index].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
        }
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(pcm.size * 2)
            .build()
        try {
            track.play()
            track.write(pcm, 0, pcm.size)
            track.stop()
        } finally {
            track.release()
        }
    }

    override fun close() {
        tts.release()
    }

    private fun find(root: File, match: (String) -> Boolean): File {
        return root.walkTopDown().firstOrNull { it.isFile && match(it.name.lowercase()) }
            ?: error("Kokoro is missing a file in ${root.absolutePath}")
    }
}
