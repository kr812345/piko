package com.krishna.piko.ear

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AndroidStt(private val context: Context) : SttProvider {
    @Volatile
    private var active: SpeechRecognizer? = null

    override suspend fun listen(): String = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            error("Speech recognition is not available on this device")
        }
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            active = recognizer
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                }
            }
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle) {
                    val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    finish()
                    if (cont.isActive) cont.resume(text.trim())
                }

                override fun onError(error: Int) {
                    finish()
                    if (!cont.isActive) return
                    when (error) {
                        SpeechRecognizer.ERROR_CLIENT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        -> cont.resume("")
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            cont.resumeWithException(SecurityException("Microphone permission is needed"))
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        -> cont.resumeWithException(IllegalStateException("Network speech failed. Try again."))
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> cont.resume("")
                        else -> cont.resumeWithException(IllegalStateException("Listening failed"))
                    }
                }

                override fun onReadyForSpeech(params: Bundle) = Unit
                override fun onBeginningOfSpeech() = Unit
                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onPartialResults(partialResults: Bundle) = Unit
                override fun onEvent(eventType: Int, params: Bundle) = Unit

                private fun finish() {
                    if (active === recognizer) active = null
                    recognizer.destroy()
                }
            })
            recognizer.startListening(intent)
            cont.invokeOnCancellation {
                if (active === recognizer) active = null
                try {
                    recognizer.cancel()
                } catch (_: Exception) {
                }
                recognizer.destroy()
            }
        }
    }

    override suspend fun transcribe(pcm: ShortArray, sampleRate: Int): String {
        error("The Android recognizer listens through the microphone")
    }

    override fun close() {
        val current = active
        active = null
        try {
            current?.cancel()
            current?.destroy()
        } catch (_: Exception) {
        }
    }
}
