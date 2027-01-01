package dev.openassist.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * Speech to text, on the device only.
 *
 * Android offers two recognisers. `createSpeechRecognizer` hands audio to
 * whichever service the user has installed, which for most phones means
 * Google's, and that one may stream audio to a server; the platform
 * documentation says so directly. `EXTRA_PREFER_OFFLINE` asks that service to
 * stay local but cannot compel it.
 *
 * `createOnDeviceSpeechRecognizer` (API 31) runs locally by definition. It is
 * marked deprecated in favour of the preference flag, which for an assistant
 * that promises nothing leaves the phone is the wrong trade, so OpenAssist uses
 * the on-device recogniser and declines to work rather than fall back to one
 * that might upload. [isAvailable] lets the setup screen say this plainly
 * instead of the user discovering it from a silent failure.
 */
class Listener(private val context: Context) {

    interface Callbacks {
        fun onReady()
        fun onLevel(rms: Float)
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(message: String, recoverable: Boolean)
    }

    private var recognizer: SpeechRecognizer? = null
    private var callbacks: Callbacks? = null

    companion object {
        private const val TAG = "OpenAssist/Listener"

        /**
         * Whether this device can recognise speech without a network.
         *
         * False is not a failure to route around: it means every word spoken
         * would go to a server, so the assistant reports it and stops.
         */
        fun isAvailable(context: Context): Boolean =
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

        fun describeError(code: Int): Pair<String, Boolean> = when (code) {
            SpeechRecognizer.ERROR_NO_MATCH ->
                "I did not catch that." to true
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                "I did not hear anything." to true
            SpeechRecognizer.ERROR_AUDIO ->
                "Something went wrong with the microphone." to false
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                "OpenAssist needs permission to use the microphone." to false
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY ->
                "The recogniser is busy." to true
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "This language is not installed for on-device recognition." to false
            SpeechRecognizer.ERROR_CLIENT ->
                "The recogniser could not start." to true
            else ->
                "Speech recognition failed." to true
        }
    }

    /** Must be called on the main thread; SpeechRecognizer requires it. */
    fun start(callbacks: Callbacks) {
        this.callbacks = callbacks

        if (!isAvailable(context)) {
            callbacks.onError(
                "This phone has no on-device speech recognition, " +
                    "and OpenAssist will not send your voice to a server.",
                false,
            )
            return
        }

        stop()

        val created = try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } catch (error: Exception) {
            Log.w(TAG, "On-device recogniser unavailable", error)
            callbacks.onError("Speech recognition is not available on this phone.", false)
            return
        }

        recognizer = created
        created.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = callbacks.onReady()

            override fun onRmsChanged(rmsdB: Float) {
                // The platform reports roughly -2..10 dB. Map to 0..1 for the
                // orb, clamped, so a shout does not peg it.
                callbacks.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
            }

            override fun onPartialResults(partialResults: Bundle?) {
                firstResult(partialResults)?.let(callbacks::onPartial)
            }

            override fun onResults(results: Bundle?) {
                val text = firstResult(results)
                if (text.isNullOrBlank()) {
                    callbacks.onError("I did not catch that.", true)
                } else {
                    callbacks.onFinal(text)
                }
            }

            override fun onError(error: Int) {
                val (message, recoverable) = describeError(error)
                callbacks.onError(message, recoverable)
            }

            override fun onBeginningOfSpeech() {}
            override fun onEndOfSpeech() {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            private fun firstResult(bundle: Bundle?): String? = bundle
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
        })

        val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            // Belt and braces: this recogniser is already local, and the flag
            // costs nothing if a future Android reroutes it.
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }

        created.startListening(request)
    }

    fun stop() {
        recognizer?.let {
            runCatching { it.stopListening() }
            // destroy() is required; a leaked recogniser keeps the microphone.
            runCatching { it.destroy() }
        }
        recognizer = null
    }
}
