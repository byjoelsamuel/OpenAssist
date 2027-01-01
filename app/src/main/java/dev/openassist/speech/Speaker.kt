package dev.openassist.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Text to speech through the engine already on the phone.
 *
 * Android's TextToSpeech can also be a network engine, so [isOffline] reports
 * what the chosen voice actually is and the setup screen shows it. Speaking is
 * a weaker privacy concern than listening, since the text is the assistant's
 * own reply rather than a recording of the user, but it is still the user's
 * business to know.
 */
class Speaker(context: Context, private val onReady: (Boolean) -> Unit = {}) {

    private var engine: TextToSpeech? = null
    private var ready = false
    private var onDone: (() -> Unit)? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                engine?.language = Locale.getDefault().takeIf {
                    engine?.isLanguageAvailable(it) == TextToSpeech.LANG_AVAILABLE
                } ?: Locale.UK
            }
            onReady(ready)
        }
    }

    /** True when the selected voice needs no network. Null before init. */
    val isOffline: Boolean?
        get() = engine?.voice?.isNetworkConnectionRequired?.let { !it }

    fun speak(text: String, onFinished: (() -> Unit)? = null) {
        val tts = engine ?: return
        if (!ready || text.isBlank()) {
            onFinished?.invoke()
            return
        }

        onDone = onFinished
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) {
                onDone?.invoke()
                onDone = null
            }

            @Deprecated("Required by the interface", ReplaceWith(""))
            override fun onError(utteranceId: String?) {
                onDone?.invoke()
                onDone = null
            }
        })

        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "openassist")
    }

    fun stop() {
        runCatching { engine?.stop() }
    }

    fun shutdown() {
        runCatching { engine?.shutdown() }
        engine = null
    }
}
