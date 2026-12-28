package app.habitfocus2027.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import app.habitfocus2027.R
import java.time.YearMonth

/**
 * Lightweight 7-column month dot history grid for 1-Line Daily Wins.
 */
class MonthDotsView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private var yearMonth: YearMonth = YearMonth.now()
    private var filledDays: Set<Int> = emptySet()
    private var selectedDay: Int = -1

    private val emptyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.stroke_subtle)
        style = Paint.Style.FILL
    }
    private val filledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.accent)
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.teal)
        style = Paint.Style.STROKE
        strokeWidth = 2f * resources.displayMetrics.density
    }

    fun setData(month: YearMonth, filledDayNumbers: Set<Int>, activeDay: Int) {
        yearMonth = month
        filledDays = filledDayNumbers
        selectedDay = activeDay
        requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val density = resources.displayMetrics.density
        val totalDays = yearMonth.lengthOfMonth()
        val offset = yearMonth.atDay(1).dayOfWeek.value - 1 // Monday=0
        val rows = ((offset + totalDays + 6) / 7).coerceAtLeast(4)
        val desiredH = (rows * 26f * density + 16f * density).toInt()
        setMeasuredDimension(w, resolveSize(desiredH, heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (width <= 0) return
        val density = resources.displayMetrics.density
        val cols = 7
        val cellW = width.toFloat() / cols
        val cellH = 26f * density
        val radius = 5.5f * density
        val offset = yearMonth.atDay(1).dayOfWeek.value - 1
        val totalDays = yearMonth.lengthOfMonth()

        for (day in 1..totalDays) {
            val idx = offset + day - 1
            val col = idx % cols
            val row = idx / cols
            val cx = col * cellW + cellW / 2f
            val cy = row * cellH + cellH / 2f + 6f * density
            val paint = if (filledDays.contains(day)) filledPaint else emptyPaint
            canvas.drawCircle(cx, cy, radius, paint)
            if (day == selectedDay) {
                canvas.drawCircle(cx, cy, radius + 3.5f * density, ringPaint)
            }
        }
    }
}
