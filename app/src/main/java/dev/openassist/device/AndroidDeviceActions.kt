package dev.openassist.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.util.Log
import kotlin.math.roundToInt

/** [DeviceActions] against the real phone. */
class AndroidDeviceActions(private val context: Context) : DeviceActions {

    private val audio by lazy {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    private val cameras by lazy {
        context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    }

    override fun setTorch(on: Boolean): Boolean = try {
        val withTorch = cameras.cameraIdList.firstOrNull { id ->
            cameras.getCameraCharacteristics(id)
                .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
        if (withTorch == null) {
            false
        } else {
            cameras.setTorchMode(withTorch, on)
            true
        }
    } catch (error: Exception) {
        Log.w(TAG, "Torch unavailable", error)
        false
    }

    override fun volumePercent(): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max <= 0) return 0
        return (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f / max).roundToInt()
    }

    override fun setVolumePercent(percent: Int): Int {
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val wanted = (percent.coerceIn(0, 100) * max / 100f).roundToInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, wanted, 0)
        return if (max <= 0) 0 else (wanted * 100f / max).roundToInt()
    }

    override fun battery(): Pair<Int, Boolean> {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return level.coerceIn(0, 100) to manager.isCharging
    }

    override fun launchableApps(): List<DeviceActions.App> {
        // Needs the <queries> entry for MAIN/LAUNCHER in the manifest, or the
        // package manager reports nothing on API 30 and above.
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager
            .queryIntentActivities(intent, 0)
            .mapNotNull { resolved ->
                val label = resolved.loadLabel(context.packageManager)?.toString()
                val name = resolved.activityInfo?.packageName
                if (label.isNullOrBlank() || name.isNullOrBlank()) {
                    null
                } else {
                    DeviceActions.App(label, name)
                }
            }
            .distinctBy { it.packageName }
    }

    override fun launch(packageName: String): Boolean {
        val launch = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: return false
        return try {
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (error: Exception) {
            Log.w(TAG, "Could not launch $packageName", error)
            false
        }
    }

    override fun setAlarm(hour: Int, minute: Int): Boolean {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, hour)
            .putExtra(AlarmClock.EXTRA_MINUTES, minute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            if (intent.resolveActivity(context.packageManager) == null) {
                false
            } else {
                context.startActivity(intent)
                true
            }
        } catch (error: Exception) {
            Log.w(TAG, "No clock app took the alarm", error)
            false
        }
    }

    // --- people ------------------------------------------------------------

    override fun canReadContacts(): Boolean =
        context.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED

    override fun findContacts(name: String): List<DeviceActions.Contact> {
        if (!canReadContacts() || name.isBlank()) return emptyList()

        val uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val columns = arrayOf(
            android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
        )

        return try {
            context.contentResolver.query(uri, columns, null, null, null)?.use { cursor ->
                val names = mutableListOf<DeviceActions.Contact>()
                val nameColumn = cursor.getColumnIndexOrThrow(columns[0])
                val numberColumn = cursor.getColumnIndexOrThrow(columns[1])
                while (cursor.moveToNext()) {
                    val found = cursor.getString(nameColumn) ?: continue
                    val number = cursor.getString(numberColumn) ?: continue
                    names += DeviceActions.Contact(found, number)
                }
                names.distinctBy { it.name to it.number }
            }.orEmpty()
        } catch (error: Exception) {
            Log.w(TAG, "Could not read contacts", error)
            emptyList()
        }
    }

    override fun dial(number: String): Boolean = start(
        Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(number))),
    )

    override fun composeMessage(number: String, body: String): Boolean {
        val intent = Intent(
            Intent.ACTION_SENDTO,
            android.net.Uri.parse("smsto:" + android.net.Uri.encode(number)),
        ).putExtra("sms_body", body)
        return start(intent)
    }

    // --- handing off to other apps ----------------------------------------

    override fun media(action: DeviceActions.MediaAction): Boolean {
        val code = when (action) {
            DeviceActions.MediaAction.PLAY_PAUSE -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
            DeviceActions.MediaAction.NEXT -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            DeviceActions.MediaAction.PREVIOUS -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            DeviceActions.MediaAction.STOP -> android.view.KeyEvent.KEYCODE_MEDIA_STOP
        }
        return try {
            // Down then up: a single event is ignored by most players.
            audio.dispatchMediaKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code),
            )
            audio.dispatchMediaKeyEvent(
                android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code),
            )
            true
        } catch (error: Exception) {
            Log.w(TAG, "Media key refused", error)
            false
        }
    }

    override fun navigateTo(place: String): Boolean {
        val query = android.net.Uri.encode(place)
        val directions = Intent(
            Intent.ACTION_VIEW,
            android.net.Uri.parse("google.navigation:q=$query"),
        )
        if (start(directions)) return true
        // Any maps app understands a geo: query, so fall back to that.
        return start(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("geo:0,0?q=$query")))
    }

    override fun webSearch(query: String): Boolean {
        val intent = Intent(Intent.ACTION_WEB_SEARCH)
            .putExtra(android.app.SearchManager.QUERY, query)
        if (start(intent)) return true
        return start(
            Intent(
                Intent.ACTION_VIEW,
                android.net.Uri.parse(
                    "https://duckduckgo.com/?q=" + android.net.Uri.encode(query),
                ),
            ),
        )
    }

    override fun openCamera(): Boolean =
        start(Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))

    override fun openSettings(panel: DeviceActions.SettingsPanel): Boolean {
        val action = when (panel) {
            DeviceActions.SettingsPanel.WIFI -> android.provider.Settings.ACTION_WIFI_SETTINGS
            DeviceActions.SettingsPanel.BLUETOOTH ->
                android.provider.Settings.ACTION_BLUETOOTH_SETTINGS
            DeviceActions.SettingsPanel.SOUND -> android.provider.Settings.ACTION_SOUND_SETTINGS
            DeviceActions.SettingsPanel.BATTERY ->
                android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS
            DeviceActions.SettingsPanel.DISPLAY -> android.provider.Settings.ACTION_DISPLAY_SETTINGS
            DeviceActions.SettingsPanel.ALL -> android.provider.Settings.ACTION_SETTINGS
        }
        return start(Intent(action))
    }

    override fun setRinger(mode: DeviceActions.Ringer): Boolean {
        val wanted = when (mode) {
            DeviceActions.Ringer.NORMAL -> AudioManager.RINGER_MODE_NORMAL
            DeviceActions.Ringer.VIBRATE -> AudioManager.RINGER_MODE_VIBRATE
            DeviceActions.Ringer.SILENT -> AudioManager.RINGER_MODE_SILENT
        }
        return try {
            audio.ringerMode = wanted
            audio.ringerMode == wanted
        } catch (error: SecurityException) {
            // Silent counts as Do Not Disturb on modern Android and needs a
            // policy grant the app deliberately does not hold.
            Log.i(TAG, "Ringer change refused by policy", error)
            false
        }
    }

    private fun start(intent: Intent): Boolean = try {
        if (intent.resolveActivity(context.packageManager) == null) {
            false
        } else {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }
    } catch (error: Exception) {
        Log.w(TAG, "Could not start ${intent.action}", error)
        false
    }

    private companion object {
        const val TAG = "OpenAssist/Device"
    }
}
