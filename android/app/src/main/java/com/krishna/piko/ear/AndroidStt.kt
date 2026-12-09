package com.krishna.piko.ear

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class AndroidStt(private val context: Context) : SttProvider {
    @Volatile
    private var active: SpeechRecognizer? = null

    override suspend fun listen(): String = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            error("Speech recognition isn’t available on this device")
        }
        // Do not set EXTRA_PREFER_OFFLINE. On many devices (incl. this phone) the
        // offline en-US pack is missing, which surfaces as LANGUAGE_PACK_ERROR / code 13
        // and aborts listening immediately.
        suspendCancellableCoroutine { cont ->
            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            active = recognizer
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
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
                    Log.w(TAG, "SpeechRecognizer onError=$error")
                    when (error) {
                        SpeechRecognizer.ERROR_CLIENT,
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        -> cont.resume("")
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                            cont.resumeWithException(SecurityException("Microphone permission is needed"))
                        SpeechRecognizer.ERROR_NETWORK,
                        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                        -> cont.resumeWithException(
                            IllegalStateException("Couldn’t reach speech services. Check your connection and try again."),
                        )
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                        -> cont.resume("")
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                        -> cont.resumeWithException(
                            IllegalStateException("Speech language isn’t available right now. Try again."),
                        )
                        SpeechRecognizer.ERROR_SERVER ->
                            cont.resumeWithException(
                                IllegalStateException("Speech services had a hiccup. Try again."),
                            )
                        else -> cont.resumeWithException(
                            IllegalStateException("Listening didn’t work. Try again."),
                        )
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
                    try {
                        recognizer.destroy()
                    } catch (_: Exception) {
                    }
                }
            })
            try {
                recognizer.startListening(intent)
            } catch (error: Exception) {
                if (active === recognizer) active = null
                try {
                    recognizer.destroy()
                } catch (_: Exception) {
                }
                if (cont.isActive) {
                    cont.resumeWithException(
                        IllegalStateException("Listening didn’t start. Try again."),
                    )
                }
                return@suspendCancellableCoroutine
            }
            cont.invokeOnCancellation {
                if (active === recognizer) active = null
                try {
                    recognizer.cancel()
                } catch (_: Exception) {
                }
                try {
                    recognizer.destroy()
                } catch (_: Exception) {
                }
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

    companion object {
        private const val TAG = "AndroidStt"
    }
}
