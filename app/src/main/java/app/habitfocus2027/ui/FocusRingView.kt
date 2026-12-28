package app.habitfocus2027.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import app.habitfocus2027.R
import kotlin.math.min

/**
 * Ultra-lightweight custom Canvas progress ring (zero chart/animation library overhead).
 */
class FocusRingView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val strokePx = 10f * resources.displayMetrics.density
    private val oval = RectF()

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = strokePx
        strokeCap = Paint.Cap.ROUND
        color = ContextCompat.getColor(context, R.color.stroke_subtle)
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
        val inset = strokePx / 2f + 4f
        val left = (width - size) / 2f + inset
        val top = (height - size) / 2f + inset
        val right = left + size - inset * 2f
        val bottom = top + size - inset * 2f
        oval.set(left, top, right, bottom)

        canvas.drawArc(oval, 0f, 360f, false, trackPaint)
        val sweep = 360f * progress
        if (sweep > 0.5f) {
            canvas.drawArc(oval, -90f, sweep, false, progressPaint)
        }
    }
}
