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
    private var failed = false
    private var onDone: (() -> Unit)? = null

    /**
     * Held until the engine finishes starting.
     *
     * TextToSpeech takes a moment to initialise, and speak() used to drop
     * anything said before then. The first reply after the assistant opens
     * lands inside that window almost every time, so the assistant showed its
     * answer on screen and said nothing at all.
     */
    private var pending: Pair<String, (() -> Unit)?>? = null

    init {
        engine = TextToSpeech(context.applicationContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            failed = !ready
            if (ready) {
                engine?.language = Locale.getDefault().takeIf {
                    engine?.isLanguageAvailable(it) == TextToSpeech.LANG_AVAILABLE
                } ?: Locale.UK
            }
            onReady(ready)

            val waiting = pending
            pending = null
            if (waiting != null) {
                if (ready) {
                    speak(waiting.first, waiting.second)
                } else {
                    // Nothing will ever be spoken, so release whoever is
                    // waiting rather than leaving the session open forever.
                    waiting.second?.invoke()
                }
            }
        }
    }

    /** True when the selected voice needs no network. Null before init. */
    val isOffline: Boolean?
        get() = engine?.voice?.isNetworkConnectionRequired?.let { !it }

    fun speak(text: String, onFinished: (() -> Unit)? = null) {
        val tts = engine
        if (tts == null || text.isBlank()) {
            onFinished?.invoke()
            return
        }

        if (!ready) {
            if (failed) {
                onFinished?.invoke()
            } else {
                // Keep only the latest: an assistant that works through a
                // backlog of stale answers is worse than one that says the
                // current one.
                pending?.second?.invoke()
                pending = text to onFinished
            }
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
        pending?.second?.invoke()
        pending = null
        runCatching { engine?.stop() }
    }

    fun shutdown() {
        pending = null
        onDone = null
        runCatching { engine?.shutdown() }
        engine = null
    }
}
