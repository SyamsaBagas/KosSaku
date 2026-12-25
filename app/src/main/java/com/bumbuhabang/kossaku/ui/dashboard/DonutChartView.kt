package com.bumbuhabang.kossaku.ui.dashboard

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.ui.UiMotion
import kotlin.math.min

class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class Slice(val value: Double, val color: Int)

    private var slices: List<Slice> = emptyList()
    private var sweepProgress: Float = 1f
    private var sweepAnimator: ValueAnimator? = null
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
        val cleaned = newSlices.filter { it.value > 0.0 }
        val changed = slices != cleaned
        slices = cleaned
        if (changed && isShown && cleaned.isNotEmpty()) {
            playEntranceAnimation()
        } else {
            invalidate()
        }
    }

    fun playEntranceAnimation() {
        sweepAnimator?.cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || slices.isEmpty()) {
            sweepProgress = 1f
            invalidate()
            return
        }
        sweepProgress = 0f
        sweepAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 520L
            interpolator = UiMotion.sleekEaseOut
            addUpdateListener { anim ->
                sweepProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        sweepAnimator?.cancel()
        sweepAnimator = null
        sweepProgress = 1f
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
        if (total <= 0.0 || sweepProgress <= 0f) return

        val maxAngleToDraw = 360f * sweepProgress
        var consumedAngle = 0f
        var startAngle = -90f
        val gap = if (slices.size > 1) 2.5f else 0f

        for (slice in slices) {
            if (consumedAngle >= maxAngleToDraw) break
            val sweep = ((slice.value / total) * 360.0).toFloat()
            val visibleSweep = min(sweep, maxAngleToDraw - consumedAngle)
            val adjustedSweep = (visibleSweep - gap).coerceAtLeast(0.5f)
            if (visibleSweep > gap * 0.5f) {
                slicePaint.color = slice.color
                canvas.drawArc(arcRect, startAngle + gap / 2f, adjustedSweep, false, slicePaint)
            }
            startAngle += sweep
            consumedAngle += sweep
        }
    }
}
