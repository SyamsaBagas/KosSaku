package com.bumbuhabang.kossaku.ui.view

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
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
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.annotation.IdRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.widget.ImageViewCompat
import androidx.navigation.NavController
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavOptions
import com.bumbuhabang.kossaku.R
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Floating compact capsule navigation bar styled with a solid Liquid Glass effect.
 *
 * Uses a real-time GPU-blurred and saturation-boosted [RenderNode] backdrop on Android 12+ (API 31+)
 * and a solid translucent frosted fallback on API 24-30, with interactive finger-drag bubble tracking.
 */
class LiquidGlassNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class NavTab(
        @IdRes val destinationId: Int,
        @DrawableRes val iconRes: Int,
        @StringRes val labelRes: Int
    )

    private data class TabHolder(
        val tab: NavTab,
        val container: LinearLayout,
        val icon: ImageView,
        val label: TextView
    )

    private val tabs = listOf(
        NavTab(R.id.nav_dashboard, R.drawable.ic_dashboard, R.string.nav_dashboard),
        NavTab(R.id.nav_menu, R.drawable.ic_menu_food, R.string.nav_menu),
        NavTab(R.id.nav_target, R.drawable.ic_target, R.string.nav_target),
        NavTab(R.id.nav_brankas, R.drawable.ic_brankas, R.string.nav_brankas)
    )

    private val tabHolders = mutableListOf<TabHolder>()
    private val rowContainer: LinearLayout

    // Solid Colors (no gradients)
    private val activeColor = ContextCompat.getColor(context, R.color.nav_active)
    private val inactiveColor = ContextCompat.getColor(context, R.color.ks_glass_nav_inactive)
    private val fillColor = ContextCompat.getColor(context, R.color.ks_glass_nav_fill)
    private val fallbackColor = ContextCompat.getColor(context, R.color.ks_glass_nav_fallback)
    private val strokeColor = ContextCompat.getColor(context, R.color.ks_glass_nav_stroke)
    private val pillColor = ContextCompat.getColor(context, R.color.ks_glass_nav_pill)
    private val pillDragColor = ContextCompat.getColor(context, R.color.ks_glass_nav_pill_drag)
    private val pillStrokeColor = ContextCompat.getColor(context, R.color.ks_glass_nav_pill_stroke)

    // Dimensions
    private val containerHorizontalPadPx = dp(4f)
    private val outerStrokeWidthPx = dp(1.2f)
    private val pillInsetPx = dp(4f)
    private val pillDragInsetPx = dp(2.4f)
    private val pillStrokeWidthPx = dp(1f)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    // Drawing Paints & Bounds
    private val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = outerStrokeWidthPx
        color = strokeColor
    }
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = pillStrokeWidthPx
        color = pillStrokeColor
    }

    private val bodyRect = RectF()
    private val rimRect = RectF()
    private val pillRect = RectF()

    private var cachedWidth = 0
    private var cachedHeight = 0

    // Active tab & sliding pill animation
    private var activeIndex = 0
    private var indicatorFraction = 0f
    private var motionStretch = 0f
    private var pillAnimator: ValueAnimator? = null

    // Interactive Finger-Drag State
    private var downX = 0f
    private var downY = 0f
    private var lastTouchX = 0f
    private var isDragging = false
    private var lastHapticIndex = 0
    private var dragProgress = 0f
    private var velocityStretch = 0f
    private var dragLiftAnimator: ValueAnimator? = null
    private val colorEvaluator = ArgbEvaluator()

    // Backdrop Blur (API 31+)
    private var backdropRef: WeakReference<View>? = null
    private var backdropRenderNode: RenderNode? = null
    private var isCapturingBackdrop = false
    private val backdropLoc = IntArray(2)
    private val selfLoc = IntArray(2)

    private val scrollChangedListener = ViewTreeObserver.OnScrollChangedListener {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isAttachedToWindow) {
            invalidate()
        }
    }
    private val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && isAttachedToWindow) {
            invalidate()
        }
    }
    private var listenersRegisteredOn: WeakReference<ViewTreeObserver>? = null

    // Navigation binding
    private var navControllerRef: WeakReference<NavController>? = null
    private var destinationChangedListener: NavController.OnDestinationChangedListener? = null

    init {
        setWillNotDraw(false)
        clipToPadding = false
        clipChildren = false
        elevation = dp(10f)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val shadowColor = ContextCompat.getColor(context, R.color.ks_glass_nav_shadow)
            outlineAmbientShadowColor = shadowColor
            outlineSpotShadowColor = shadowColor
        }

        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val radius = view.height / 2f
                outline.setRoundRect(0, 0, view.width, view.height, radius)
                outline.alpha = 0.85f
            }
        }
        clipToOutline = true

        rowContainer = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = tabs.size.toFloat()
            gravity = Gravity.CENTER_VERTICAL
            setPadding(containerHorizontalPadPx.toInt(), 0, containerHorizontalPadPx.toInt(), 0)
        }
        addView(
            rowContainer,
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
        )

        val nunitoSemibold = ResourcesCompat.getFont(context, R.font.nunito_semibold)
        buildTabs(nunitoSemibold)
        applyTabStyles(activeIndex)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun buildTabs(labelFont: Typeface?) {
        val iconSizePx = dp(19f).toInt()
        val labelTopMarginPx = dp(1.5f).toInt()

        tabs.forEachIndexed { index, tab ->
            val labelText = context.getString(tab.labelRes)
            val tabView = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                isClickable = true
                isFocusable = true
                contentDescription = labelText
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    1f
                )
            }

            val iconView = ImageView(context).apply {
                setImageResource(tab.iconRes)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(iconSizePx, iconSizePx)
            }

            val textView = TextView(context).apply {
                text = labelText
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                gravity = Gravity.CENTER
                includeFontPadding = false
                if (labelFont != null) {
                    typeface = labelFont
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    topMargin = labelTopMarginPx
                }
            }

            tabView.addView(iconView)
            tabView.addView(textView)

            tabView.setOnTouchListener { v, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        v.animate().scaleX(1f).scaleY(1f).setDuration(140L).start()
                    }
                }
                false
            }

            tabView.setOnClickListener {
                onTabClicked(index, tab)
            }

            rowContainer.addView(tabView)
            tabHolders.add(TabHolder(tab, tabView, iconView, textView))
        }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                lastTouchX = ev.x
                isDragging = false
                lastHapticIndex = activeIndex
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.x - downX
                val dy = ev.y - downY
                val startedInActiveSlot = isTouchInsideSlot(downX, activeIndex)
                val threshold = if (startedInActiveSlot) touchSlop * 0.5f else touchSlop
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
                    val threshold = if (isTouchInsideSlot(downX, activeIndex)) touchSlop * 0.5f else touchSlop
                    if (abs(dx) > threshold && abs(dx) > abs(dy) * 0.75f) {
                        beginDrag(event.x)
                    } else {
                        return true
                    }
                }

                val slotWidth = currentSlotWidth()
                if (slotWidth <= 0f) return true

                val rawFraction = ((event.x - containerHorizontalPadPx) / slotWidth) - 0.5f
                val maxIndex = tabs.lastIndex.toFloat()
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
                updateProximityTabStyles(indicatorFraction)

                val nearestIndex = indicatorFraction.roundToInt().coerceIn(0, tabs.lastIndex)
                if (nearestIndex != lastHapticIndex) {
                    lastHapticIndex = nearestIndex
                    performDetentHaptic()
                }

                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (isDragging) {
                    val targetIndex = indicatorFraction.roundToInt().coerceIn(0, tabs.lastIndex)
                    finishDragTo(targetIndex, commitNavigation = true)
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                if (isDragging) {
                    finishDragTo(activeIndex, commitNavigation = false)
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun isTouchInsideSlot(x: Float, slotIndex: Int): Boolean {
        val slotWidth = currentSlotWidth()
        if (slotWidth <= 0f) return false
        val start = containerHorizontalPadPx + slotIndex * slotWidth
        return x in start..(start + slotWidth)
    }

    private fun currentSlotWidth(): Float {
        val innerWidth = max(0f, width - containerHorizontalPadPx * 2f)
        return if (tabs.isNotEmpty()) innerWidth / tabs.size else 0f
    }

    private fun beginDrag(x: Float) {
        isDragging = true
        lastTouchX = x
        pillAnimator?.cancel()
        motionStretch = 0f
        tabHolders.forEach { holder ->
            holder.container.animate().cancel()
            holder.container.scaleX = 1f
            holder.container.scaleY = 1f
        }
        parent?.requestDisallowInterceptTouchEvent(true)
        animateDragProgress(1f)
    }

    private fun finishDragTo(targetIndex: Int, commitNavigation: Boolean) {
        isDragging = false
        parent?.requestDisallowInterceptTouchEvent(false)
        animateDragProgress(0f)
        velocityStretch = 0f

        if (commitNavigation) {
            val navController = navControllerRef?.get()
            val alreadyAtTarget = navController?.currentDestination?.id == tabs[targetIndex].destinationId
            selectTab(targetIndex, animate = true, overshoot = 0.85f)
            if (!alreadyAtTarget) {
                onTabClicked(targetIndex, tabs[targetIndex])
            }
        } else {
            selectTab(targetIndex, animate = true, overshoot = 0.85f)
        }
    }

    private fun animateDragProgress(target: Float) {
        dragLiftAnimator?.cancel()
        val start = dragProgress
        dragLiftAnimator = ValueAnimator.ofFloat(start, target).apply {
            duration = if (target > 0f) 140L else 220L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                dragProgress = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun updateProximityTabStyles(fraction: Float) {
        tabHolders.forEachIndexed { index, holder ->
            val distance = abs(fraction - index)
            val proximity = (1f - distance).coerceIn(0f, 1f)
            val blendedColor = colorEvaluator.evaluate(proximity, inactiveColor, activeColor) as Int
            ImageViewCompat.setImageTintList(holder.icon, ColorStateList.valueOf(blendedColor))
            holder.label.setTextColor(blendedColor)
            val isBold = proximity > 0.55f
            holder.label.setTypeface(holder.label.typeface, if (isBold) Typeface.BOLD else Typeface.NORMAL)

            val scale = 1.0f + 0.12f * proximity
            holder.icon.animate().cancel()
            holder.icon.scaleX = scale
            holder.icon.scaleY = scale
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

    /**
     * Attaches the view rendered behind the floating bar so Android 12+ devices can render
     * real-time frosted Liquid Glass backdrop refraction.
     */
    fun attachBackdrop(view: View) {
        unregisterBackdropObservers()
        backdropRef = WeakReference(view)
        if (isAttachedToWindow) {
            registerBackdropObservers(view)
        }
        invalidate()
    }

    /**
     * Binds this navigation bar to a Jetpack [NavController], keeping selected tab state and
     * sliding pill synchronized with destination changes.
     */
    fun setupWithNavController(navController: NavController) {
        detachNavControllerListener()
        navControllerRef = WeakReference(navController)

        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            val matchedIndex = tabs.indexOfFirst { tab ->
                destination.hierarchy.any { it.id == tab.destinationId }
            }
            if (matchedIndex >= 0 && !isDragging) {
                selectTab(matchedIndex, animate = isLaidOut)
            }
            post { invalidate() }
        }
        destinationChangedListener = listener
        navController.addOnDestinationChangedListener(listener)

        navController.currentDestination?.let { current ->
            val initialIndex = tabs.indexOfFirst { tab ->
                current.hierarchy.any { it.id == tab.destinationId }
            }
            if (initialIndex >= 0) {
                selectTab(initialIndex, animate = false)
            }
        }
    }

    private fun onTabClicked(index: Int, tab: NavTab) {
        val navController = navControllerRef?.get() ?: return
        val currentDestId = navController.currentDestination?.id
        if (currentDestId == tab.destinationId) {
            selectTab(index, animate = true)
            return
        }

        val startDestId = navController.graph.findStartDestination().id
        if (tab.destinationId == startDestId) {
            val popped = navController.popBackStack(startDestId, inclusive = false, saveState = true) ||
                navController.popBackStack(startDestId, inclusive = false)
            if (popped) {
                return
            }
        }

        val options = NavOptions.Builder()
            .setLaunchSingleTop(true)
            .setRestoreState(true)
            .setPopUpTo(startDestId, inclusive = false, saveState = true)
            .build()

        runCatching {
            navController.navigate(tab.destinationId, null, options)
        }
    }

    private fun selectTab(index: Int, animate: Boolean, overshoot: Float = 0.7f) {
        if (index !in tabs.indices) return
        val changed = index != activeIndex
        activeIndex = index
        applyTabStyles(index)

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
            duration = 260L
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

    private fun applyTabStyles(selectedIndex: Int) {
        tabHolders.forEachIndexed { index, holder ->
            val selected = index == selectedIndex
            val tint = if (selected) activeColor else inactiveColor
            holder.container.isSelected = selected
            ImageViewCompat.setImageTintList(holder.icon, ColorStateList.valueOf(tint))
            holder.label.setTextColor(tint)
            holder.label.setTypeface(holder.label.typeface, if (selected) Typeface.BOLD else Typeface.NORMAL)

            val targetScale = if (selected) 1.06f else 1.0f
            if (isLaidOut) {
                holder.icon.animate().scaleX(targetScale).scaleY(targetScale).setDuration(180L).start()
            } else {
                holder.icon.scaleX = targetScale
                holder.icon.scaleY = targetScale
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        backdropRef?.get()?.let { registerBackdropObservers(it) }
    }

    override fun onDetachedFromWindow() {
        pillAnimator?.cancel()
        pillAnimator = null
        dragLiftAnimator?.cancel()
        dragLiftAnimator = null
        unregisterBackdropObservers()
        detachNavControllerListener()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            backdropRenderNode?.discardDisplayList()
        }
        backdropRenderNode = null
        super.onDetachedFromWindow()
    }

    private fun registerBackdropObservers(backdrop: View) {
        val observer = backdrop.viewTreeObserver
        if (observer.isAlive) {
            observer.addOnScrollChangedListener(scrollChangedListener)
            observer.addOnGlobalLayoutListener(globalLayoutListener)
            listenersRegisteredOn = WeakReference(observer)
        }
    }

    private fun unregisterBackdropObservers() {
        val observer = listenersRegisteredOn?.get()
        if (observer != null && observer.isAlive) {
            observer.removeOnScrollChangedListener(scrollChangedListener)
            observer.removeOnGlobalLayoutListener(globalLayoutListener)
        }
        listenersRegisteredOn = null
    }

    private fun detachNavControllerListener() {
        val nav = navControllerRef?.get()
        val listener = destinationChangedListener
        if (nav != null && listener != null) {
            nav.removeOnDestinationChangedListener(listener)
        }
        destinationChangedListener = null
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        cachedWidth = w
        cachedHeight = h
        val wf = w.toFloat()
        val hf = h.toFloat()
        bodyRect.set(0f, 0f, wf, hf)
        val halfStroke = outerStrokeWidthPx / 2f
        rimRect.set(halfStroke, halfStroke, wf - halfStroke, hf - halfStroke)
        updatePillBoundsAndColor()
    }

    private fun isLiveBlurActive(hardwareAccelerated: Boolean): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            hardwareAccelerated &&
            !isInEditMode &&
            backdropRef?.get() != null
    }

    private fun updatePillBoundsAndColor() {
        val w = cachedWidth.toFloat()
        val h = cachedHeight.toFloat()
        if (w <= 0f || h <= 0f) return

        val innerWidth = max(0f, w - containerHorizontalPadPx * 2f)
        val slotWidth = innerWidth / tabs.size
        val slotLeft = containerHorizontalPadPx + indicatorFraction * slotWidth

        val stretchPad = dp(4f) * motionStretch
        val swellPad = dp(3.5f) * dragProgress
        val directionalLeft = if (velocityStretch < 0f) velocityStretch * dragProgress else 0f
        val directionalRight = if (velocityStretch > 0f) velocityStretch * dragProgress else 0f

        val minEdge = containerHorizontalPadPx + pillInsetPx * 0.35f
        val maxEdge = w - containerHorizontalPadPx - pillInsetPx * 0.35f

        val left = (slotLeft + pillInsetPx - stretchPad - swellPad + directionalLeft)
            .coerceIn(minEdge, maxEdge)
        val right = (slotLeft + slotWidth - pillInsetPx + stretchPad + swellPad + directionalRight)
            .coerceIn(left, maxEdge)

        val verticalInset = pillInsetPx + (pillDragInsetPx - pillInsetPx) * dragProgress
        pillRect.set(left, verticalInset, right, h - verticalInset)
        pillPaint.color = colorEvaluator.evaluate(dragProgress.coerceIn(0f, 1f), pillColor, pillDragColor) as Int
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val useLiveBlur = isLiveBlurActive(canvas.isHardwareAccelerated)
        if (useLiveBlur && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            drawBlurredBackdrop(canvas, width, height)
        }

        val capsuleRadius = h / 2f

        // 1. Solid translucent glass body fill (no gradient)
        bodyPaint.color = if (useLiveBlur) fillColor else fallbackColor
        canvas.drawRoundRect(bodyRect, capsuleRadius, capsuleRadius, bodyPaint)

        // 2. Animated & draggable solid liquid glass active pill
        updatePillBoundsAndColor()
        if (pillRect.width() > 0f && pillRect.height() > 0f) {
            val pillRadius = pillRect.height() / 2f
            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillPaint)
            canvas.drawRoundRect(pillRect, pillRadius, pillRadius, pillRimPaint)
        }

        // 3. Solid outer glass rim stroke
        val rimRadius = max(0f, capsuleRadius - outerStrokeWidthPx / 2f)
        canvas.drawRoundRect(rimRect, rimRadius, rimRadius, rimPaint)
    }

    @RequiresApi(Build.VERSION_CODES.S)
    private fun drawBlurredBackdrop(canvas: Canvas, width: Int, height: Int) {
        val backdrop = backdropRef?.get() ?: return
        if (isCapturingBackdrop || !backdrop.isLaidOut || backdrop.width <= 0 || backdrop.height <= 0) {
            return
        }

        val node = backdropRenderNode ?: RenderNode("LiquidGlassNavBackdrop").also { created ->
            val satMatrix = ColorMatrix().apply { setSaturation(1.32f) }
            val satEffect = RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(satMatrix))
            val blurEffect = RenderEffect.createBlurEffect(6f, 6f, Shader.TileMode.MIRROR)
            created.setRenderEffect(RenderEffect.createChainEffect(blurEffect, satEffect))
            backdropRenderNode = created
        }

        val scaledW = max(1, ceil(width / DOWNSAMPLE_FACTOR).toInt())
        val scaledH = max(1, ceil(height / DOWNSAMPLE_FACTOR).toInt())
        node.setPosition(0, 0, scaledW, scaledH)

        backdrop.getLocationInWindow(backdropLoc)
        getLocationInWindow(selfLoc)
        val dx = (backdropLoc[0] - selfLoc[0]).toFloat()
        val dy = (backdropLoc[1] - selfLoc[1]).toFloat()

        isCapturingBackdrop = true
        try {
            val recording = node.beginRecording(scaledW, scaledH)
            try {
                recording.scale(1f / DOWNSAMPLE_FACTOR, 1f / DOWNSAMPLE_FACTOR)
                recording.translate(dx, dy)
                backdrop.draw(recording)
            } finally {
                node.endRecording()
            }

            canvas.save()
            canvas.scale(DOWNSAMPLE_FACTOR, DOWNSAMPLE_FACTOR)
            canvas.drawRenderNode(node)
            canvas.restore()
        } catch (_: Throwable) {
            // Gracefully fall back to solid translucent fill if backdrop drawing is unavailable
        } finally {
            isCapturingBackdrop = false
        }
    }

    private fun dp(value: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value,
            resources.displayMetrics
        )
    }

    private companion object {
        private const val DOWNSAMPLE_FACTOR = 4f
    }
}
