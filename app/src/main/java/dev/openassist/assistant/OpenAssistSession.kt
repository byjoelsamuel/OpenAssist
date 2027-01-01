package dev.openassist.assistant

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import dev.openassist.R
import dev.openassist.speech.Listener
import dev.openassist.speech.Speaker
import dev.openassist.ui.OrbView

/**
 * One conversation, from the side-button hold to the answer.
 *
 * The content view returned by [onCreateContentView] is the window the system
 * shows over whatever the user was doing, which is why the orb needs no overlay
 * permission of its own.
 */
class OpenAssistSession(context: Context) : VoiceInteractionSession(context) {

    private val main = Handler(Looper.getMainLooper())
    private val assistant = Assistant()

    private lateinit var root: View
    private lateinit var orb: OrbView
    private lateinit var transcriptView: TextView
    private lateinit var answerView: TextView

    private var listener: Listener? = null
    private var speaker: Speaker? = null
    private var finished = false

    override fun onCreateContentView(): View {
        root = LayoutInflater.from(context).inflate(R.layout.session_overlay, null)
        orb = root.findViewById(R.id.orb)
        transcriptView = root.findViewById(R.id.transcript)
        answerView = root.findViewById(R.id.answer)

        // Tapping outside the card dismisses, the way Siri and Gemini behave.
        root.findViewById<View>(R.id.scrim).setOnClickListener { finishPolitely() }

        speaker = Speaker(context)
        return root
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)

        // SHOW_SOURCE_PUSH_TO_TALK means a physical button, which is the case
        // this app was built for. Other sources get the same flow; knowing the
        // difference is useful for logging and for deciding whether to listen
        // straight away.
        val fromButton = showFlags and SHOW_SOURCE_PUSH_TO_TALK != 0

        // Let the session's window be reachable: without this the shade or a
        // system dialog can sit in front of the assistant.
        runCatching { closeSystemDialogs() }

        transcriptView.text = ""
        answerView.text = ""
        orb.state = OrbView.State.LISTENING
        transcriptView.setText(R.string.listening)

        if (fromButton || args == null) startListening()
    }

    private fun startListening() {
        val created = Listener(context)
        listener = created

        created.start(object : Listener.Callbacks {
            override fun onReady() {
                orb.state = OrbView.State.LISTENING
            }

            override fun onLevel(rms: Float) {
                orb.level = rms
            }

            override fun onPartial(text: String) {
                transcriptView.text = text
            }

            override fun onFinal(text: String) {
                transcriptView.text = text
                respondTo(text)
            }

            override fun onError(message: String, recoverable: Boolean) {
                orb.state = OrbView.State.SPEAKING
                answerView.text = message
                speaker?.speak(message) { main.post { finishPolitely() } }
            }
        })
    }

    private fun respondTo(text: String) {
        orb.state = OrbView.State.THINKING
        listener?.stop()

        // Matching is a regex pass over a handful of patterns, so it returns
        // well inside a frame and needs no thread of its own.
        val response = assistant.handle(text)

        orb.state = OrbView.State.SPEAKING
        answerView.text = response.display
        speaker?.speak(response.speech) {
            main.postDelayed({ finishPolitely() }, DISMISS_DELAY_MS)
        }
    }

    private fun finishPolitely() {
        if (finished) return
        finished = true
        main.post {
            orb.state = OrbView.State.IDLE
            hide()
        }
    }

    override fun onHide() {
        releaseAudio()
        super.onHide()
    }

    private fun releaseAudio() {
        // The microphone and the TTS engine both survive a hidden window, so
        // they are released here rather than in onDestroy.
        listener?.stop()
        listener = null
        speaker?.stop()
    }

    override fun onDestroy() {
        releaseAudio()
        speaker?.shutdown()
        speaker = null
        assistant.shutdown()
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private companion object {
        /** Long enough to read the answer, short enough not to be in the way. */
        const val DISMISS_DELAY_MS = 1_200L
    }
}
