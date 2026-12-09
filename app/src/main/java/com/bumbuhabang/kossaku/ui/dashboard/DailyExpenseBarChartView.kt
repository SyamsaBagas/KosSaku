package com.bumbuhabang.kossaku.ui.dashboard

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.bumbuhabang.kossaku.R
import kotlin.math.max

class DailyExpenseBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    data class DayPoint(
        val label: String,
        val shortAmount: String,
        val amount: Double,
        val isToday: Boolean
    )

    private var points: List<DayPoint> = emptyList()
    private var dailyAllowance: Double = 0.0

    private val density = resources.displayMetrics.density
    private val scaledDensity = resources.displayMetrics.scaledDensity

    private val colorSafe = ContextCompat.getColor(context, R.color.ks_green_500)
    private val colorToday = ContextCompat.getColor(context, R.color.ks_sun)
    private val colorOver = ContextCompat.getColor(context, R.color.ks_danger_pill)
    private val colorTrack = ContextCompat.getColor(context, R.color.surface_subtle)
    private val colorLimit = ContextCompat.getColor(context, R.color.ks_green_700)
    private val colorText = ContextCompat.getColor(context, R.color.on_surface)
    private val colorSubText = ContextCompat.getColor(context, R.color.text_secondary)

    private val nunitoBold: Typeface =
        ResourcesCompat.getFont(context, R.font.nunito_semibold) ?: Typeface.DEFAULT_BOLD

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorTrack
    }
    private val limitLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = colorLimit
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        pathEffect = DashPathEffect(floatArrayOf(6f * density, 4f * density), 0f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11.5f * scaledDensity
        typeface = nunitoBold
    }
    private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 10f * scaledDensity
        typeface = nunitoBold
        color = colorSubText
    }
    private val barRect = RectF()

    fun setData(dayPoints: List<DayPoint>, allowance: Double) {
        points = dayPoints
        dailyAllowance = allowance
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (points.isEmpty()) return

        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val topSpace = 22f * density
        val bottomSpace = 26f * density
        val chartTop = topSpace
        val chartBottom = h - bottomSpace
        val chartHeight = (chartBottom - chartTop).coerceAtLeast(10f)

        val maxSpent = points.maxOfOrNull { it.amount } ?: 0.0
        val maxVal = max(max(maxSpent, dailyAllowance), 10_000.0) * 1.12

        val count = points.size
        val slotWidth = w / count
        val barWidth = (slotWidth * 0.52f).coerceAtMost(28f * density)
        val corner = barWidth / 2f

        // Garis batas jatah harian jika sudah diatur
        if (dailyAllowance > 0.0 && dailyAllowance <= maxVal) {
            val ratio = (dailyAllowance / maxVal).toFloat().coerceIn(0f, 1f)
            val limitY = chartBottom - ratio * chartHeight
            canvas.drawLine(8f * density, limitY, w - 8f * density, limitY, limitLinePaint)
        }

        points.forEachIndexed { index, pt ->
            val cx = slotWidth * index + slotWidth / 2f
            val left = cx - barWidth / 2f
            val right = cx + barWidth / 2f

            // Track latar belakang batang
            barRect.set(left, chartTop, right, chartBottom)
            canvas.drawRoundRect(barRect, corner, corner, trackPaint)

            // Batang pengeluaran
            if (pt.amount > 0.0) {
                val ratio = (pt.amount / maxVal).toFloat().coerceIn(0.06f, 1f)
                val barTop = chartBottom - ratio * chartHeight
                barRect.set(left, barTop, right, chartBottom)

                barPaint.color = when {
                    dailyAllowance > 0.0 && pt.amount > dailyAllowance -> colorOver
                    pt.isToday -> colorToday
                    else -> colorSafe
                }
                canvas.drawRoundRect(barRect, corner, corner, barPaint)

                // Nominal singkat di atas batang
                valuePaint.color = if (pt.isToday) colorText else colorSubText
                canvas.drawText(pt.shortAmount, cx, (barTop - 5f * density).coerceAtLeast(11f * density), valuePaint)
            }

            // Label hari di bawah batang
            labelPaint.color = if (pt.isToday) colorText else colorSubText
            canvas.drawText(pt.label, cx, h - 7f * density, labelPaint)
        }
    }
}
