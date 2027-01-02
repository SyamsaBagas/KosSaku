package com.bumbuhabang.kossaku.ui.view

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatTextView
import com.bumbuhabang.kossaku.ui.UiMotion

/**
 * Custom TextView yang merender animasi angka bergulir vertikal (odometer / rolling numbers)
 * per digit saat nilai Rupiah berubah, dan otomatis mematikan animasi saat Reduced Motion aktif.
 */
class RollingNumberTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = android.R.attr.textViewStyle
) : AppCompatTextView(context, attrs, defStyleAttr) {

    private var oldText: String = ""
    private var targetText: String = ""
    private var rollProgress: Float = 1f
    private var rollUp: Boolean = true
    private var rollAnimator: ValueAnimator? = null
    private var isInternalSetText: Boolean = false

    override fun setText(text: CharSequence?, type: BufferType?) {
        if (!isInternalSetText) {
            rollAnimator?.cancel()
            val str = text?.toString().orEmpty()
            oldText = str
            targetText = str
            rollProgress = 1f
        }
        super.setText(text, type)
    }

    fun setRollingText(newText: String, increasing: Boolean = true, durationMs: Long = 380L) {
        if (newText == targetText && rollProgress >= 1f) {
            if (text?.toString() != newText) text = newText
            return
        }
        val previous = targetText.ifEmpty { text?.toString().orEmpty() }
        rollAnimator?.cancel()

        if (UiMotion.isReducedMotion(context) ||
            !isLaidOut ||
            previous.isBlank() ||
            previous == newText ||
            !previous.any { it.isDigit() } ||
            !newText.any { it.isDigit() }
        ) {
            oldText = newText
            targetText = newText
            rollProgress = 1f
            text = newText
            invalidate()
            return
        }

        oldText = previous
        targetText = newText
        rollUp = increasing
        rollProgress = 0f
        // Update underlying TextView text so measurement/accessibility stays accurate
        isInternalSetText = true
        text = newText
        isInternalSetText = false

        rollAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = UiMotion.sleekEaseOut
            addUpdateListener { anim ->
                rollProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    fun snapText(newText: String) {
        rollAnimator?.cancel()
        oldText = newText
        targetText = newText
        rollProgress = 1f
        text = newText
        invalidate()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        rollAnimator?.cancel()
        rollProgress = 1f
    }

    override fun onDraw(canvas: Canvas) {
        if (rollProgress >= 1f || oldText.isEmpty() || targetText.isEmpty()) {
            super.onDraw(canvas)
            return
        }

        val p = paint
        p.color = currentTextColor
        val fm = p.fontMetrics
        val lineHeight = (fm.descent - fm.ascent)
        val baselineY = paddingTop + ((height - paddingTop - paddingBottom - lineHeight) / 2f) - fm.ascent

        val maxLen = maxOf(oldText.length, targetText.length)
        val paddedOld = oldText.padStart(maxLen, ' ')
        val paddedNew = targetText.padStart(maxLen, ' ')

        val targetWidth = p.measureText(targetText)
        val startX = paddingStart.toFloat()

        canvas.save()
        canvas.clipRect(
            paddingStart,
            paddingTop,
            width - paddingEnd,
            height - paddingBottom
        )

        var x = startX
        val direction = if (rollUp) -1f else 1f
        val totalShift = lineHeight * 1.05f

        for (i in 0 until maxLen) {
            val oldChar = paddedOld[i]
            val newChar = paddedNew[i]
            val charStr = if (newChar != ' ') newChar.toString() else ""
            val oldStr = if (oldChar != ' ') oldChar.toString() else ""
            val adv = if (charStr.isNotEmpty()) p.measureText(charStr) else 0f

            if (oldChar == newChar) {
                if (charStr.isNotEmpty()) {
                    p.alpha = 255
                    canvas.drawText(charStr, x, baselineY, p)
                }
            } else {
                // Slight per-column wave so digits roll with natural odometer lag
                val columnRatio = (i.toFloat() / maxLen.coerceAtLeast(1)) * 0.22f
                val localProgress = ((rollProgress - columnRatio) / (1f - columnRatio)).coerceIn(0f, 1f)

                if (oldStr.isNotEmpty()) {
                    val outAlpha = ((1f - localProgress) * 255f).toInt().coerceIn(0, 255)
                    val outY = baselineY + direction * totalShift * localProgress
                    p.alpha = outAlpha
                    canvas.drawText(oldStr, x, outY, p)
                }
                if (charStr.isNotEmpty()) {
                    val inAlpha = (localProgress * 255f).toInt().coerceIn(0, 255)
                    val inY = baselineY - direction * totalShift * (1f - localProgress)
                    p.alpha = inAlpha
                    canvas.drawText(charStr, x, inY, p)
                }
            }
            x += adv
            if (x - startX > targetWidth + lineHeight) break
        }
        p.alpha = 255
        canvas.restore()
    }
}
