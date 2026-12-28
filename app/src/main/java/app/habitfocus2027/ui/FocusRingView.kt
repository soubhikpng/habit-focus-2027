package app.habitfocus2027.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import app.habitfocus2027.R
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Ultra-lightweight custom Canvas chronometer progress ring with 12 subtle
 * dial tick marks (zero chart/animation library overhead).
 */
class FocusRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val strokePx = 9f * density
    private val oval = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.stroke_subtle)
    }

    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.text_muted)
        alpha = 115
    }

    private val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.accent)
    }

    var progress: Float = 0f
        set(value) {
            field = value.coerceIn(0f, 1f)
            invalidate()
        }

    var isBreakMode: Boolean = false
        set(value) {
            field = value
            progressPaint.color = ContextCompat.getColor(
                context,
                if (value) R.color.teal else R.color.accent
            )
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = min(width, height).toFloat()
        val cx = width / 2f
        val cy = height / 2f
        val inset = strokePx / 2f + 12f * density
        val radius = size / 2f - inset
        oval.set(cx - radius, cy - radius, cx + radius, cy + radius)

        // 12 calm chronometer dial ticks
        val innerR = radius - 12f * density
        val outerR = radius - 6.5f * density
        for (i in 0 until 12) {
            val angle = Math.toRadians((i * 30 - 90).toDouble())
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            tickPaint.alpha = if (i % 3 == 0) 180 else 90
            canvas.drawLine(
                cx + cosA * innerR,
                cy + sinA * innerR,
                cx + cosA * outerR,
                cy + sinA * outerR,
                tickPaint
            )
        }

        canvas.drawArc(oval, 0f, 360f, false, trackPaint)
        val sweep = 360f * progress
        if (sweep > 0.5f) {
            canvas.drawArc(oval, -90f, sweep, false, progressPaint)
        }
    }
}
