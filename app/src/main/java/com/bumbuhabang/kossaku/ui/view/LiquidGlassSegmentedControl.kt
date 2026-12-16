package com.bumbuhabang.kossaku.ui.view

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import com.bumbuhabang.kossaku.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Interactive solid Liquid Glass segmented capsule control.
 *
 * Supports tap selection and smooth finger-drag bubble tracking (with rubber-band edge
 * resistance, directional jelly stretch, lens swell, proximity text color & scale blending,
 * haptic detents, and spring snap on release) without gradients.
 */
class LiquidGlassSegmentedControl @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private var segments: List<String> = listOf("Insight", "Transaksi", "Riwayat")
    private val labelViews = mutableListOf<TextView>()
    private val rowContainer: LinearLayout
    private val labelFont: Typeface? = ResourcesCompat.getFont(context, R.font.nunito_semibold)

    // Solid Colors (no gradients)
    private val trackColor = ContextCompat.getColor(context, R.color.ks_glass_seg_track)
    private val trackStrokeColor = ContextCompat.getColor(context, R.color.ks_glass_seg_track_stroke)
    private val pillColor = ContextCompat.getColor(context, R.color.ks_glass_seg_pill)
    private val pillDragColor = ContextCompat.getColor(context, R.color.ks_glass_seg_pill_drag)
    private val pillStrokeColor = ContextCompat.getColor(context, R.color.ks_glass_seg_pill_stroke)
    private val activeTextColor = ContextCompat.getColor(context, R.color.ks_glass_seg_text_active)
    private val inactiveTextColor = ContextCompat.getColor(context, R.color.ks_glass_seg_text_inactive)

    // Dimensions
    private val containerPadPx = dp(3f)
    private val outerStrokeWidthPx = dp(1f)
    private val pillInsetPx = dp(3f)
    private val pillDragInsetPx = dp(1.8f)
    private val pillStrokeWidthPx = dp(1f)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // Paints & Bounds
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = trackColor
    }
    private val trackRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = outerStrokeWidthPx
        color = trackStrokeColor
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = pillStrokeWidthPx
        color = pillStrokeColor
    }

    private val trackRect = RectF()
    private val trackRimRect = RectF()
    private val pillRect = RectF()

    private var cachedWidth = 0
    private var cachedHeight = 0

    // Selection & Drag State
    private var selectedIndex = 1
    private var indicatorFraction = 1f
    private var motionStretch = 0f
    private var pillAnimator: ValueAnimator? = null

    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var isDragging = false
    private var lastHapticIndex = 1
    private var dragProgress = 0f
    private var velocityStretch = 0f
    private var dragLiftAnimator: ValueAnimator? = null
    private val colorEvaluator = ArgbEvaluator()

    private var onSegmentSelectedListener: ((Int) -> Unit)? = null

    init {
        setWillNotDraw(false)
        clipToPadding = false
        clipChildren = false

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, view.height / 2f)
            }
        }
        clipToOutline = true

        rowContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(containerPadPx.toInt(), 0, containerPadPx.toInt(), 0)
        }
        addView(
            rowContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        rebuildSegmentViews()
        applySegmentStyles(selectedIndex)
    }

    fun setSegments(labels: List<String>) {
        if (labels.isEmpty()) return
        segments = labels.toList()
        selectedIndex = selectedIndex.coerceIn(0, segments.lastIndex)
        indicatorFraction = selectedIndex.toFloat()
        lastHapticIndex = selectedIndex
        rebuildSegmentViews()
        applySegmentStyles(selectedIndex)
        updatePillBoundsAndColor()
        invalidate()
    }

    fun setSelectedIndex(index: Int, animate: Boolean = true) {
        if (index !in segments.indices) return
        if (isDragging) return
        selectSegment(index, animate = animate)
    }

    fun setOnSegmentSelectedListener(listener: ((Int) -> Unit)?) {
        onSegmentSelectedListener = listener
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun rebuildSegmentViews() {
        rowContainer.removeAllViews()
        labelViews.clear()
        rowContainer.weightSum = segments.size.toFloat()

        segments.forEachIndexed { index, title ->
            val tv = TextView(context).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                isClickable = true
                isFocusable = true
                contentDescription = title
                if (labelFont != null) {
                    typeface = labelFont
                }
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1f
                )
            }

            tv.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(80L).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        val targetScale = if (index == selectedIndex) 1.03f else 1.0f
                        v.animate().scaleX(targetScale).scaleY(targetScale).setDuration(130L).start()
                    }
                }
                false
            }

            tv.setOnClickListener {
                val changed = index != selectedIndex
                selectSegment(index, animate = true)
                if (changed) {
                    onSegmentSelectedListener?.invoke(index)
                }
            }

            rowContainer.addView(tv)
            labelViews.add(tv)
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastTouchX = ev.x
                isDragging = false
                lastHapticIndex = selectedIndex
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val startedInActiveSlot = isTouchInsideSlot(downX, selectedIndex)
                val threshold = if (startedInActiveSlot) touchSlop * 0.45f else touchSlop * 0.85f
                if (abs(dx) > threshold && abs(dx) > abs(dy) * 0.75f) {
                    beginDrag(ev.x)
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                lastTouchX = event.x
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!isDragging) {
                    val dx = event.x - downX
                    val dy = event.y - downY
                    val threshold = if (isTouchInsideSlot(downX, selectedIndex)) {
                        touchSlop * 0.45f
                    } else {
                        touchSlop * 0.85f
                    }
                    if (abs(dx) > threshold && abs(dx) > abs(dy) * 0.75f) {
                        beginDrag(event.x)
                    } else {
                        return true
                    }
                }

                val slotWidth = currentSlotWidth()
                if (slotWidth <= 0f) return true

                val rawFraction = ((event.x - containerPadPx) / slotWidth) - 0.5f
                val maxIndex = segments.lastIndex.toFloat()
                val rubberFraction = when {
                    rawFraction < 0f -> (rawFraction * 0.25f).coerceAtLeast(-0.14f)
                    rawFraction > maxIndex -> (maxIndex + (rawFraction - maxIndex) * 0.25f)
                        .coerceAtMost(maxIndex + 0.14f)
                    else -> rawFraction
                }

                val instantStretch = ((event.x - lastTouchX) * 0.35f).coerceIn(-dp(7f), dp(7f))
                velocityStretch = velocityStretch * 0.55f + instantStretch * 0.45f
                lastTouchX = event.x

                indicatorFraction = rubberFraction
                updateProximityLabelStyles(indicatorFraction)

                val nearestIndex = indicatorFraction.roundToInt().coerceIn(0, segments.lastIndex)
                if (nearestIndex != lastHapticIndex) {
                    lastHapticIndex = nearestIndex
                    performDetentHaptic()
                }

                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isDragging) {
                    val targetIndex = indicatorFraction.roundToInt().coerceIn(0, segments.lastIndex)
                    finishDragTo(targetIndex, notifyListener = true)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    finishDragTo(selectedIndex, notifyListener = false)
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun isTouchInsideSlot(x: Float, slotIndex: Int): Boolean {
        val slotWidth = currentSlotWidth()
        if (slotWidth <= 0f) return false
        val start = containerPadPx + slotIndex * slotWidth
        return x in start..(start + slotWidth)
    }

    private fun currentSlotWidth(): Float {
        val innerWidth = max(0f, width - containerPadPx * 2f)
        return if (segments.isNotEmpty()) innerWidth / segments.size else 0f
    }

    private fun beginDrag(x: Float) {
        isDragging = true
        lastTouchX = x
        pillAnimator?.cancel()
        motionStretch = 0f
        parent?.requestDisallowInterceptTouchEvent(true)
        animateDragProgress(1f)
    }

    private fun finishDragTo(targetIndex: Int, notifyListener: Boolean) {
        isDragging = false
        parent?.requestDisallowInterceptTouchEvent(false)
        animateDragProgress(0f)
        velocityStretch = 0f

        val changed = targetIndex != selectedIndex
        selectSegment(targetIndex, animate = true, overshoot = 0.85f)
        if (notifyListener && changed) {
            onSegmentSelectedListener?.invoke(targetIndex)
        }
    }

    private fun animateDragProgress(target: Float) {
        dragLiftAnimator?.cancel()
        val start = dragProgress
        dragLiftAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = if (target > 0f) 130L else 210L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                dragProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateProximityLabelStyles(fraction: Float) {
        labelViews.forEachIndexed { index, tv ->
            val distance = abs(fraction - index)
            val proximity = (1f - distance).coerceIn(0f, 1f)
            val blendedColor = colorEvaluator.evaluate(proximity, inactiveTextColor, activeTextColor) as Int
            tv.setTextColor(blendedColor)
            val isBold = proximity > 0.55f
            tv.setTypeface(labelFont, if (isBold) Typeface.BOLD else Typeface.NORMAL)

            val scale = 1.0f + 0.04f * proximity
            tv.animate().cancel()
            tv.scaleX = scale
            tv.scaleY = scale
        }
    }

    private fun selectSegment(index: Int, animate: Boolean, overshoot: Float = 0.7f) {
        if (index !in segments.indices) return
        val changed = index != selectedIndex
        selectedIndex = index
        applySegmentStyles(index)

        val target = index.toFloat()
        if (!animate || !isLaidOut) {
            pillAnimator?.cancel()
            indicatorFraction = target
            motionStretch = 0f
            updatePillBoundsAndColor()
            invalidate()
            return
        }

        if (!changed && abs(indicatorFraction - target) < 0.001f) {
            return
        }

        pillAnimator?.cancel()
        val start = indicatorFraction
        pillAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 240L
            interpolator = OvershootInterpolator(overshoot)
            addUpdateListener { anim ->
                val rawProgress = anim.animatedFraction.coerceIn(0f, 1f)
                val eased = anim.animatedValue as Float
                indicatorFraction = start + (target - start) * eased
                motionStretch = sin(rawProgress * Math.PI).toFloat()
                updatePillBoundsAndColor()
                invalidate()
            }
            start()
        }
    }

    private fun applySegmentStyles(activeIndex: Int) {
        labelViews.forEachIndexed { index, tv ->
            val active = index == activeIndex
            tv.isSelected = active
            tv.setTextColor(if (active) activeTextColor else inactiveTextColor)
            tv.setTypeface(labelFont, if (active) Typeface.BOLD else Typeface.NORMAL)
            val targetScale = if (active) 1.03f else 1.0f
            if (isLaidOut) {
                tv.animate().scaleX(targetScale).scaleY(targetScale).setDuration(160L).start()
            } else {
                tv.scaleX = targetScale
                tv.scaleY = targetScale
            }
        }
    }

    private fun performDetentHaptic() {
        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        performHapticFeedback(code)
    }

    override fun onDetachedFromWindow() {
        pillAnimator?.cancel()
        pillAnimator = null
        dragLiftAnimator?.cancel()
        dragLiftAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cachedWidth = w
        cachedHeight = h
        val wf = w.toFloat()
        val hf = h.toFloat()
        trackRect.set(0f, 0f, wf, hf)
        val halfStroke = outerStrokeWidthPx / 2f
        trackRimRect.set(halfStroke, halfStroke, wf - halfStroke, hf - halfStroke)
        updatePillBoundsAndColor()
    }

    private fun updatePillBoundsAndColor() {
        val w = cachedWidth.toFloat()
        val h = cachedHeight.toFloat()
        if (w <= 0f || h <= 0f || segments.isEmpty()) return

        val innerWidth = max(0f, w - containerPadPx * 2f)
        val slotWidth = innerWidth / segments.size
        val slotLeft = containerPadPx + indicatorFraction * slotWidth

        val stretchPad = dp(3.5f) * motionStretch
        val swellPad = dp(3f) * dragProgress
        val directionalLeft = if (velocityStretch < 0f) velocityStretch * dragProgress else 0f
        val directionalRight = if (velocityStretch > 0f) velocityStretch * dragProgress else 0f

        val minEdge = containerPadPx * 0.5f
        val maxEdge = w - containerPadPx * 0.5f

        val left = (slotLeft + pillInsetPx * 0.25f - stretchPad - swellPad + directionalLeft)
            .coerceIn(minEdge, maxEdge)
        val right = (slotLeft + slotWidth - pillInsetPx * 0.25f + stretchPad + swellPad + directionalRight)
            .coerceIn(left, maxEdge)

        val verticalInset = pillInsetPx + (pillDragInsetPx - pillInsetPx) * dragProgress
        pillRect.set(left, verticalInset, right, h - verticalInset)
        pillPaint.color = colorEvaluator.evaluate(dragProgress.coerceIn(0f, 1f), pillColor, pillDragColor) as Int
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val capsuleRadius = h / 2f

        // 1. Solid frosted translucent glass track (no gradient)
        canvas.drawRoundRect(trackRect, capsuleRadius, capsuleRadius, trackPaint)

        // 2. Draggable & sliding solid Liquid Glass active bubble pill
        updatePillBoundsAndColor()
        if (pillRect.width() > 0f && pillRect.height() > 0f) {
            val pillRadius = pillRect.height() / 2f
            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillPaint)
            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillRimPaint)
        }

        // 3. Solid outer track rim stroke
        val rimRadius = max(0f, capsuleRadius - outerStrokeWidthPx / 2f)
        canvas.drawRoundRect(trackRimRect, rimRadius, rimRadius, trackRimPaint)
    }

    private fun dp(value: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        )
    }
}
