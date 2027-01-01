package dev.openassist.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.content.ContextCompat
import dev.openassist.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * The pastel orb shown while the assistant is open.
 *
 * Drawn with Canvas rather than built from Compose: this view lives in a window
 * owned by a service, not an Activity, and Compose there needs lifecycle and
 * saved-state owners wired onto the decor view by hand. A few gradients cost
 * less and cannot break that way.
 *
 * Three blobs drift on circles of their own at slightly different speeds, so
 * the overlap between them keeps changing and the motion never repeats on a
 * beat the eye can catch.
 */
class OrbView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    enum class State { IDLE, LISTENING, THINKING, SPEAKING }

    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val palette = intArrayOf(
        ContextCompat.getColor(context, R.color.orb_pink),
        ContextCompat.getColor(context, R.color.orb_lilac),
        ContextCompat.getColor(context, R.color.orb_blue),
        ContextCompat.getColor(context, R.color.orb_mint),
        ContextCompat.getColor(context, R.color.orb_peach),
    )

    /** Drift speed per blob, deliberately not whole multiples of each other. */
    private val speeds = floatArrayOf(1.0f, 0.73f, 1.31f)

    private var phase = 0f
    private var animator: ValueAnimator? = null

    /** 0..1, how loud the speaker is right now. Drives the halo only. */
    var level: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            // Ease towards the new level so a single loud syllable does not
            // make the orb jump.
            smoothedLevel += (field - smoothedLevel) * 0.25f
        }

    private var smoothedLevel = 0f

    var state: State = State.IDLE
        set(value) {
            if (field == value) return
            field = value
            if (value == State.IDLE) stopAnimating() else startAnimating()
            invalidate()
        }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (state != State.IDLE) startAnimating()
    }

    override fun onDetachedFromWindow() {
        // An animator left running holds the view and keeps the process awake.
        stopAnimating()
        super.onDetachedFromWindow()
    }

    private fun startAnimating() {
        if (animator != null) return
        animator = ValueAnimator.ofFloat(0f, (Math.PI * 2).toFloat()).apply {
            duration = 4_000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener {
                phase = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopAnimating() {
        animator?.cancel()
        animator = null
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val centreX = width / 2f
        val centreY = height / 2f
        val radius = min(width, height) / 2f

        // Listening breathes with the voice; thinking pulses on its own so the
        // user can tell the difference without reading anything.
        val breath = when (state) {
            State.LISTENING -> 1f + smoothedLevel * 0.18f
            State.THINKING -> 1f + 0.06f * sin(phase * 3f)
            State.SPEAKING -> 1f + 0.10f * sin(phase * 2f)
            State.IDLE -> 1f
        }

        val orbRadius = radius * 0.62f * breath

        if (smoothedLevel > 0.01f && state == State.LISTENING) {
            haloPaint.shader = RadialGradient(
                centreX, centreY, radius,
                intArrayOf(Color.TRANSPARENT, withAlpha(palette[1], 0.25f), Color.TRANSPARENT),
                floatArrayOf(0.55f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(centreX, centreY, radius * (0.8f + smoothedLevel * 0.2f), haloPaint)
        }

        // Each blob orbits a small circle, so the gradients slide across one
        // another instead of rotating as a rigid group.
        val drift = orbRadius * 0.22f
        for (index in 0 until 3) {
            val angle = phase * speeds[index] + index * (Math.PI * 2 / 3).toFloat()
            val x = centreX + cos(angle) * drift
            val y = centreY + sin(angle) * drift

            blobPaint.shader = RadialGradient(
                x, y, orbRadius,
                intArrayOf(
                    withAlpha(palette[index], 0.95f),
                    withAlpha(palette[index + 1], 0.55f),
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawCircle(x, y, orbRadius, blobPaint)
        }
    }

    private fun withAlpha(color: Int, fraction: Float): Int = Color.argb(
        (255 * fraction).toInt().coerceIn(0, 255),
        Color.red(color),
        Color.green(color),
        Color.blue(color),
    )
}
