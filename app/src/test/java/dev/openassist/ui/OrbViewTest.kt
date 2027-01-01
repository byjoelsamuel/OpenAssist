package dev.openassist.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import java.io.File
import kotlin.test.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the orb.
 *
 * The orb's only job is to be looked at, so a test of its state transitions
 * would prove nothing about whether anything appears on screen. Robolectric in
 * NATIVE graphics mode runs the real Canvas, so these draw the production view
 * and inspect the pixels that come out.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class OrbViewTest {

    private fun render(state: OrbView.State, level: Float = 0f, size: Int = 256): Bitmap {
        val view = OrbView(ApplicationProvider.getApplicationContext())
        view.state = state
        view.level = level
        view.measure(
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(size, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, size, size)

        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        return bitmap
    }

    private fun colouredPixelCount(bitmap: Bitmap): Int {
        var count = 0
        for (x in 0 until bitmap.width step 2) {
            for (y in 0 until bitmap.height step 2) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 16) count++
            }
        }
        return count
    }

    @Test
    fun `the orb draws something when listening`() {
        val bitmap = render(OrbView.State.LISTENING, level = 0.5f)
        val painted = colouredPixelCount(bitmap)
        assertTrue(painted > 500, "the orb drew almost nothing: $painted pixels")
    }

    @Test
    fun `the centre of the orb is pastel rather than saturated`() {
        val bitmap = render(OrbView.State.LISTENING)
        val centre = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)

        val red = Color.red(centre)
        val green = Color.green(centre)
        val blue = Color.blue(centre)
        val brightest = maxOf(red, green, blue)
        val dimmest = minOf(red, green, blue)

        // Pastel means light and low-saturation: bright overall, with the
        // channels close together. A saturated colour separates them.
        assertTrue(brightest > 140, "the orb is too dark to read as pastel: $red,$green,$blue")
        assertTrue(
            brightest - dimmest < 120,
            "the orb is too saturated to read as pastel: $red,$green,$blue",
        )
    }

    @Test
    fun `an idle orb still renders so the setup screen is not blank`() {
        assertTrue(colouredPixelCount(render(OrbView.State.IDLE)) > 500)
    }

    @Test
    fun `a louder voice paints more of the view than a quiet one`() {
        val quiet = colouredPixelCount(render(OrbView.State.LISTENING, level = 0f))
        val loud = colouredPixelCount(render(OrbView.State.LISTENING, level = 1f))
        assertTrue(loud > quiet, "the halo did not respond to level: quiet=$quiet loud=$loud")
    }

    @Test
    fun `write previews for a human to look at`() {
        // Not an assertion so much as the only way to actually see the thing.
        val out = File(System.getProperty("orb.preview.dir") ?: "build/orb-preview")
        out.mkdirs()
        for (state in OrbView.State.entries) {
            val level = if (state == OrbView.State.LISTENING) 0.8f else 0f
            val bitmap = render(state, level, size = 512)
            File(out, "orb-${state.name.lowercase()}.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
        assertTrue(out.listFiles()?.isNotEmpty() == true)
    }
}
