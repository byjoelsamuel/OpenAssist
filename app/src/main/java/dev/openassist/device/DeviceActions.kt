package dev.openassist.device

/**
 * The things a skill can ask of the phone.
 *
 * An interface rather than direct calls so skills stay free of Android and
 * testable on a build machine. The real implementation is
 * [AndroidDeviceActions]; tests use a fake.
 */
interface DeviceActions {

    data class App(val label: String, val packageName: String)

    /** Torch on or off. Returns false when the phone has no torch. */
    fun setTorch(on: Boolean): Boolean

    /** Media volume as a percentage, 0..100. */
    fun volumePercent(): Int

    /** Set media volume, 0..100. Returns the value actually applied. */
    fun setVolumePercent(percent: Int): Int

    /** Battery charge, 0..100, and whether it is charging. */
    fun battery(): Pair<Int, Boolean>

    /** Installed apps that can be launched. */
    fun launchableApps(): List<App>

    /** Launch an app. Returns false when it could not be started. */
    fun launch(packageName: String): Boolean

    /** Hand the system an alarm for this time. Returns false if nothing took it. */
    fun setAlarm(hour: Int, minute: Int): Boolean
}
