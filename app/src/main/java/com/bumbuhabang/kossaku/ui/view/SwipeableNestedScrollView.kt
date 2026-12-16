package com.bumbuhabang.kossaku.ui.view

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.util.TypedValue
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import androidx.core.widget.NestedScrollView
import kotlin.math.abs

/**
 * [NestedScrollView] that detects horizontal left/right swipes to switch dashboard sections
 * across both clickable and non-clickable child views without interfering with vertical scrolling,
 * [LiquidGlassSegmentedControl] dragging, or [HorizontalScrollView] chip scrolling.
 */
class SwipeableNestedScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : NestedScrollView(context, attrs, defStyleAttr) {

    private var canSwipeCallback: ((direction: Int) -> Boolean)? = null
    private var onSwipeCallback: ((direction: Int) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val minSwipeDistancePx = dp(36f)
    private val minFlingDistancePx = dp(20f)
    private val minFlingVelocityPx = dp(220f)

    private var downX = 0f
    private var downY = 0f
    private var ignoreHorizontalGesture = false
    private var isTrackingHorizontal = false
    private var isTrackingVertical = false
    private var velocityTracker: VelocityTracker? = null
    private val hitLocation = IntArray(2)

    /**
     * Registers callbacks for horizontal swipe navigation.
     * `direction` is `+1` for swipe left (next tab) and `-1` for swipe right (previous tab).
     */
    fun setHorizontalSwipeHandler(
        canSwipe: (direction: Int) -> Boolean,
        onSwipe: (direction: Int) -> Unit
    ) {
        canSwipeCallback = canSwipe
        onSwipeCallback = onSwipe
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                initGestureDown(ev)
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (tryStartHorizontalSwipe(ev)) {
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                resetGestureState()
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (velocityTracker == null) {
                    initGestureDown(ev)
                } else {
                    velocityTracker?.addMovement(ev)
                }
                val handled = super.onTouchEvent(ev)
                return handled || !ignoreHorizontalGesture
            }
            MotionEvent.ACTION_MOVE -> {
                velocityTracker?.addMovement(ev)
                if (!isTrackingHorizontal && tryStartHorizontalSwipe(ev)) {
                    val cancelEvent = MotionEvent.obtain(ev).apply {
                        action = MotionEvent.ACTION_CANCEL
                    }
                    try {
                        super.onTouchEvent(cancelEvent)
                    } finally {
                        cancelEvent.recycle()
                    }
                    return true
                }
                if (isTrackingHorizontal) {
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                if (isTrackingHorizontal) {
                    velocityTracker?.addMovement(ev)
                    val totalDx = ev.x - downX
                    velocityTracker?.computeCurrentVelocity(1000)
                    val velocityX = abs(velocityTracker?.xVelocity ?: 0f)
                    val isDistanceMet = abs(totalDx) >= minSwipeDistancePx
                    val isFlingMet = abs(totalDx) >= minFlingDistancePx && velocityX >= minFlingVelocityPx
                    if (isDistanceMet || isFlingMet) {
                        val direction = if (totalDx < 0f) 1 else -1
                        if (canSwipeCallback?.invoke(direction) == true) {
                            onSwipeCallback?.invoke(direction)
                        }
                    }
                    resetGestureState()
                    return true
                }
                resetGestureState()
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasHorizontal = isTrackingHorizontal
                resetGestureState()
                if (wasHorizontal) {
                    return true
                }
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun initGestureDown(ev: MotionEvent) {
        downX = ev.x
        downY = ev.y
        isTrackingHorizontal = false
        isTrackingVertical = false
        ignoreHorizontalGesture = isTouchInsideExcludedChild(this, ev.rawX, ev.rawY)
        resetVelocityTracker()
        if (!ignoreHorizontalGesture) {
            velocityTracker = VelocityTracker.obtain().apply { addMovement(ev) }
        }
    }

    private fun tryStartHorizontalSwipe(ev: MotionEvent): Boolean {
        if (ignoreHorizontalGesture || isTrackingHorizontal || isTrackingVertical) {
            return false
        }
        val dx = ev.x - downX
        val dy = ev.y - downY
        if (abs(dx) > touchSlop && abs(dx) > abs(dy) * 1.15f) {
            val direction = if (dx < 0f) 1 else -1
            if (canSwipeCallback?.invoke(direction) == true) {
                isTrackingHorizontal = true
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
        } else if (abs(dy) > touchSlop * 1.25f && abs(dy) > abs(dx) * 1.2f) {
            isTrackingVertical = true
        }
        return false
    }

    override fun onDetachedFromWindow() {
        resetVelocityTracker()
        super.onDetachedFromWindow()
    }

    private fun resetGestureState() {
        isTrackingHorizontal = false
        isTrackingVertical = false
        ignoreHorizontalGesture = false
        parent?.requestDisallowInterceptTouchEvent(false)
        resetVelocityTracker()
    }

    private fun resetVelocityTracker() {
        velocityTracker?.recycle()
        velocityTracker = null
    }

    private fun isTouchInsideExcludedChild(view: View, rawX: Float, rawY: Float): Boolean {
        if (view.visibility != View.VISIBLE) return false
        if (view !== this && (view is LiquidGlassSegmentedControl || view is HorizontalScrollView)) {
            view.getLocationOnScreen(hitLocation)
            val left = hitLocation[0].toFloat()
            val top = hitLocation[1].toFloat()
            val right = left + view.width
            val bottom = top + view.height
            if (rawX in left..right && rawY in top..bottom) {
                return true
            }
        }
        if (view is ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                if (isTouchInsideExcludedChild(view.getChildAt(i), rawX, rawY)) {
                    return true
                }
            }
        }
        return false
    }

    private fun dp(value: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        )
    }
}
