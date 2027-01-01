package dev.openassist.assistant

import android.service.voice.VoiceInteractionService
import android.util.Log

/**
 * The always-registered half of the assistant.
 *
 * The system binds this once OpenAssist is the chosen digital assistant, and
 * keeps it bound. It must stay cheap: the platform documentation says anything
 * heavy, and showing UI in particular, belongs in the session service, which
 * runs in its own process.
 *
 * Nothing listens here. The microphone opens only when a session starts, which
 * happens when the user holds the side button.
 */
class OpenAssistVoiceService : VoiceInteractionService() {

    override fun onReady() {
        // Initialisation belongs here rather than onCreate, per the platform
        // documentation: the service is not usable until this point.
        super.onReady()
        Log.i(TAG, "OpenAssist is the active assistant")
    }

    override fun onShutdown() {
        Log.i(TAG, "No longer the active assistant")
        super.onShutdown()
    }

    private companion object {
        const val TAG = "OpenAssist/Service"
    }
}
