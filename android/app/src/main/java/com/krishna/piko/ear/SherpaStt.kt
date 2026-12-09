package com.krishna.piko.ear

import android.annotation.SuppressLint
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class SherpaStt(modelDir: File) : SttProvider {
    private val recognizer: OnlineRecognizer

    init {
        val encoder = find(modelDir) { it.startsWith("encoder") && it.endsWith(".onnx") }
        val decoder = find(modelDir) { it.startsWith("decoder") && it.endsWith(".onnx") }
        val joiner = find(modelDir) { it.startsWith("joiner") && it.endsWith(".onnx") }
        val tokens = find(modelDir) { it == "tokens.txt" }
        val config = OnlineRecognizerConfig()
        config.featConfig.sampleRate = 16_000
        config.featConfig.featureDim = 80
        config.modelConfig.transducer.encoder = encoder.absolutePath
        config.modelConfig.transducer.decoder = decoder.absolutePath
        config.modelConfig.transducer.joiner = joiner.absolutePath
        config.modelConfig.tokens = tokens.absolutePath
        config.modelConfig.numThreads = 2
        config.modelConfig.debug = false
        config.decodingMethod = "greedy_search"
        config.enableEndpoint = true
        recognizer = OnlineRecognizer(null as AssetManager, config)
    }

    @SuppressLint("MissingPermission")
    override suspend fun listen(): String = withContext(Dispatchers.Default) {
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(rate / 5)
        val record = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            rate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            min * 2,
        )
        val stream = recognizer.createStream("")
        try {
            record.startRecording()
            val shorts = ShortArray(min)
            val started = System.currentTimeMillis()
            while (System.currentTimeMillis() - started < 20_000) {
                val n = record.read(shorts, 0, shorts.size)
                if (n <= 0) continue
                val samples = FloatArray(n) { shorts[it] / 32768f }
                stream.acceptWaveform(samples, rate)
                while (recognizer.isReady(stream)) recognizer.decode(stream)
                if (recognizer.isEndpoint(stream)) break
            }
            stream.inputFinished()
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            record.stop()
            record.release()
            stream.release()
        }
    }

    override suspend fun transcribe(pcm: ShortArray, sampleRate: Int): String = withContext(Dispatchers.Default) {
        val stream = recognizer.createStream("")
        try {
            val samples = FloatArray(pcm.size) { pcm[it] / 32768f }
            stream.acceptWaveform(samples, sampleRate)
            stream.inputFinished()
            while (recognizer.isReady(stream)) recognizer.decode(stream)
            recognizer.getResult(stream).text.trim()
        } finally {
            stream.release()
        }
    }

    override fun close() {
        recognizer.release()
    }

    private fun find(root: File, match: (String) -> Boolean): File {
        return root.walkTopDown().firstOrNull { it.isFile && match(it.name.lowercase()) }
            ?: error("The recognizer model is missing a file in ${root.absolutePath}")
    }
}
