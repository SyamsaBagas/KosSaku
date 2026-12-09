package com.bumbuhabang.kossaku.ui.dashboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.bumbuhabang.kossaku.R
import kotlin.math.min

class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Slice(val value: Double, val color: Int)

    private var slices: List<Slice> = emptyList()
    private val arcRect = RectF()
    private val trackColor = ContextCompat.getColor(context, R.color.surface_subtle)

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }

    fun setSlices(newSlices: List<Slice>) {
        slices = newSlices.filter { it.value > 0.0 }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val size = min(w, h)
        if (size <= 0f) return

        val strokeWidth = size * 0.17f
        trackPaint.strokeWidth = strokeWidth
        trackPaint.color = trackColor
        slicePaint.strokeWidth = strokeWidth

        val pad = strokeWidth / 2f + 4f
        val cx = w / 2f
        val cy = h / 2f
        val radius = (size / 2f) - pad
        arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)

        canvas.drawArc(arcRect, 0f, 360f, false, trackPaint)

        val total = slices.sumOf { it.value }
        if (total <= 0.0) return

        var startAngle = -90f
        val gap = if (slices.size > 1) 2.5f else 0f

        slices.forEach { slice ->
            val sweep = ((slice.value / total) * 360.0).toFloat()
            val adjustedSweep = (sweep - gap).coerceAtLeast(1f)
            slicePaint.color = slice.color
            canvas.drawArc(arcRect, startAngle + gap / 2f, adjustedSweep, false, slicePaint)
            startAngle += sweep
        }
    }
}
