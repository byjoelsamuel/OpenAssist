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

    private companion object {
        const val TAG = "OpenAssist/Device"
    }
}
