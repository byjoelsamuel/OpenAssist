package dev.openassist.assistant

import android.speech.RecognitionService
import android.speech.SpeechRecognizer

/**
 * Present because the platform requires it, and deliberately inert.
 *
 * `<voice-interaction-service>` must name a `recognitionService`, so an
 * assistant app has to declare one. OpenAssist does its recognition inside the
 * session with the on-device recogniser, so nothing should ever bind this.
 *
 * It refuses rather than quietly forwarding audio somewhere: a component that
 * accepted recordings and passed them on would be exactly the thing this app
 * exists not to be. A caller that lands here gets an error it can report.
 */
class OpenAssistRecognitionService : RecognitionService() {

    override fun onStartListening(recognizerIntent: android.content.Intent?, listener: Callback?) {
        listener?.error(SpeechRecognizer.ERROR_CLIENT)
    }

    override fun onCancel(listener: Callback?) {}

    override fun onStopListening(listener: Callback?) {}
}
