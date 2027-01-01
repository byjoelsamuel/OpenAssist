package dev.openassist

import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import dev.openassist.assistant.Assistant
import dev.openassist.device.AndroidDeviceActions
import dev.openassist.speech.Listener

/**
 * Setup and status.
 *
 * Three things have to be true before the side button reaches OpenAssist: it
 * holds the assistant role, it has the microphone, and the phone can recognise
 * speech locally. Each is shown with its real state, because an assistant that
 * silently does nothing is worse than one that says what is missing.
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var assistantRow: StatusRow
    private lateinit var micRow: StatusRow
    private lateinit var offlineRow: StatusRow

    private class StatusRow(
        val container: LinearLayout,
        val status: TextView,
        val action: Button,
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_setup)

        assistantRow = StatusRow(
            findViewById(R.id.row_assistant),
            findViewById(R.id.status_assistant),
            findViewById(R.id.action_assistant),
        )
        micRow = StatusRow(
            findViewById(R.id.row_mic),
            findViewById(R.id.status_mic),
            findViewById(R.id.action_mic),
        )
        offlineRow = StatusRow(
            findViewById(R.id.row_offline),
            findViewById(R.id.status_offline),
            findViewById(R.id.action_offline),
        )

        assistantRow.action.setOnClickListener { requestAssistantRole() }
        micRow.action.setOnClickListener { requestMicrophone() }
        offlineRow.action.setOnClickListener { openVoiceInputSettings() }

        // Built with the real device actions so the list matches what the
        // assistant will actually answer on this phone.
        val assistant = Assistant(AndroidDeviceActions(this))
        findViewById<TextView>(R.id.capabilities).text =
            assistant.capabilities().joinToString("\n") { "\u2022 $it" }
        findViewById<TextView>(R.id.examples).text =
            EXAMPLES.joinToString("\n") { "\u201C$it\u201D" }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        val isAssistant = holdsAssistantRole()
        assistantRow.status.text = if (isAssistant) {
            "Holding the assistant role. Hold the side button to try it."
        } else {
            "Not yet the assistant. The side button still opens the old one."
        }
        assistantRow.action.isEnabled = !isAssistant

        val hasMic = ContextCompat.checkSelfPermission(
            this, Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        micRow.status.text = if (hasMic) {
            "Granted. Audio is recognised on this device."
        } else {
            "Not granted. OpenAssist cannot hear you yet."
        }
        micRow.action.isEnabled = !hasMic

        val offline = Listener.isAvailable(this)
        offlineRow.status.text = if (offline) {
            "Available. Nothing you say leaves the phone."
        } else {
            "Not installed. OpenAssist will not send your voice to a server, " +
                "so it cannot listen until an on-device language is installed."
        }
        offlineRow.action.isEnabled = !offline
    }

    private fun holdsAssistantRole(): Boolean {
        // ROLE_ASSISTANT is API 29; minSdk is 31, so RoleManager is always here.
        val roles = getSystemService(RoleManager::class.java) ?: return false
        return roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT) &&
            roles.isRoleHeld(RoleManager.ROLE_ASSISTANT)
    }

    private fun requestAssistantRole() {
        val roles = getSystemService(RoleManager::class.java)
        if (roles != null && roles.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            startActivityForResult(
                roles.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT),
                REQUEST_ROLE,
            )
        } else {
            // Some devices decline the role request but still allow the choice
            // in Settings, so send the user there rather than dead-ending.
            startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))
        }
    }

    private fun requestMicrophone() = ActivityCompat.requestPermissions(
        this, arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC,
    )

    private fun openVoiceInputSettings() =
        startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS))

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ROLE) refresh()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) refresh()
    }

    private companion object {
        const val REQUEST_ROLE = 1
        const val REQUEST_MIC = 2

        val EXAMPLES = listOf(
            "What time is it",
            "Set a timer for five minutes",
            "Turn on the torch",
            "Open WhatsApp",
            "What's 15 percent of 80",
            "Set an alarm for 7 30",
            "What's the battery",
            "What can you do",
        )
    }
}
