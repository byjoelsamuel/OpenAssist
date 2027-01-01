package dev.openassist.assistant

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionSession
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.TextView
import androidx.core.content.ContextCompat
import dev.openassist.R
import dev.openassist.device.AndroidDeviceActions
import dev.openassist.skills.builtin.IntroSkill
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
    private val assistant = Assistant(AndroidDeviceActions(context))

    private lateinit var root: View
    private lateinit var orb: OrbView
    private lateinit var transcriptView: TextView
    private lateinit var answerView: TextView

    private var listener: Listener? = null
    private var speaker: Speaker? = null
    private var finished = false

    private val watchdog = Runnable {
        Log.w(TAG, "The recogniser produced nothing before the deadline")
        fail(context.getString(R.string.recogniser_silent))
    }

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

        // A session that is shown always listens. This was once gated on the
        // show source being a physical button, which is how it is summoned on
        // some phones but not others: a Galaxy passes a different source and
        // non-null args, so listening never began while the UI had already
        // said "Listening". It sat there silently, which is the worst possible
        // failure for something with no other way to report itself.
        Log.i(TAG, "Session shown: flags=$showFlags args=${args != null}")

        // Let the session's window be reachable: without this the shade or a
        // system dialog can sit in front of the assistant.
        runCatching { closeSystemDialogs() }

        finished = false
        transcriptView.text = ""
        answerView.text = ""
        orb.state = OrbView.State.LISTENING
        transcriptView.setText(R.string.listening)

        if (!hasMicrophonePermission()) {
            // The session cannot request a permission itself, so say what to do.
            fail(context.getString(R.string.needs_microphone))
            return
        }

        // The introduction is spoken before the microphone opens. Doing both
        // at once meant the recogniser heard the assistant introducing itself
        // and transcribed it as the user's first request.
        if (shouldIntroduce()) {
            markIntroduced()
            orb.state = OrbView.State.SPEAKING
            answerView.text = IntroSkill.FIRST_RUN_WRITTEN
            transcriptView.text = ""
            speaker?.speak(IntroSkill.FIRST_RUN_SPOKEN) {
                main.post {
                    if (!finished) {
                        answerView.text = ""
                        orb.state = OrbView.State.LISTENING
                        transcriptView.setText(R.string.listening)
                        startListening()
                    }
                }
            }
        } else {
            startListening()
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

    /** Says hello once, ever, then gets out of the way. */
    private fun shouldIntroduce(): Boolean =
        !context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(KEY_INTRODUCED, false)

    private fun markIntroduced() =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_INTRODUCED, true).apply()

    private fun startListening() {
        val created = Listener(context)
        listener = created

        // Nothing should be able to leave the orb spinning with no explanation.
        // If the recogniser never calls back at all, this says so rather than
        // letting the session sit silent until the user gives up.
        armWatchdog()

        created.start(object : Listener.Callbacks {
            override fun onReady() {
                heard()
                orb.state = OrbView.State.LISTENING
            }

            override fun onLevel(rms: Float) {
                heard()
                orb.level = rms
            }

            override fun onPartial(text: String) {
                heard()
                transcriptView.text = text
            }

            override fun onFinal(text: String) {
                cancelWatchdog()
                transcriptView.text = text
                respondTo(text)
            }

            override fun onError(message: String, recoverable: Boolean) {
                cancelWatchdog()
                fail(message)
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

    /** Report a problem out loud and on screen, then close. */
    private fun fail(message: String) {
        cancelWatchdog()
        listener?.stop()
        orb.state = OrbView.State.SPEAKING
        answerView.text = message
        transcriptView.text = ""
        speaker?.speak(message) {
            main.postDelayed({ finishPolitely() }, DISMISS_DELAY_MS)
        }
    }

    private fun armWatchdog() {
        cancelWatchdog()
        main.postDelayed(watchdog, SILENCE_TIMEOUT_MS)
    }

    /** The recogniser is alive, so push the deadline back. */
    private fun heard() {
        main.removeCallbacks(watchdog)
        main.postDelayed(watchdog, SILENCE_TIMEOUT_MS)
    }

    private fun cancelWatchdog() = main.removeCallbacks(watchdog)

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
        cancelWatchdog()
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

        /**
         * How long to wait for any sign of life from the recogniser.
         *
         * Reset on every callback, so it only fires when nothing at all is
         * happening. Generous, because a cold recogniser can take a moment.
         */
        const val SILENCE_TIMEOUT_MS = 12_000L

        const val PREFS = "openassist"
        const val KEY_INTRODUCED = "introduced"
        const val TAG = "OpenAssist/Session"
    }
}
