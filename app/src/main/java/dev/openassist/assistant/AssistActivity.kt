package dev.openassist.assistant

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * Fallback entry point.
 *
 * Some devices route the assist gesture as an ACTION_ASSIST activity launch
 * rather than a voice-interaction session. This exists so OpenAssist still
 * opens there. It hands straight over to the setup screen, which can explain
 * what is missing, rather than trying to run a second copy of the assistant.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, dev.openassist.SetupActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        finish()
    }
}
