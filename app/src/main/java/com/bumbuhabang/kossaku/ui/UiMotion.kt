package com.bumbuhabang.kossaku.ui

import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.View
import android.view.animation.OvershootInterpolator
import android.view.animation.PathInterpolator
import android.widget.ProgressBar
import android.widget.TextView
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import kotlin.math.abs

/**
 * Reusable, lightweight micro-interactions & UI motion helpers.
 * Keeps animations consistent, tactile, and responsive without altering business logic.
 */
object UiMotion {

    val sleekEaseOut = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    private val subtleEaseInOut = PathInterpolator(0.42f, 0f, 0.2f, 1f)
    private val springOvershoot = OvershootInterpolator(1.35f)

    /**
     * Attaches a subtle tactile press-down scale bounce to interactive buttons, cards, and tiles
     * without consuming touch events (so standard click listeners, accessibility, and ripples work normally).
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachPressBounce(vararg views: View?, pressedScale: Float = 0.96f) {
        views.forEach { view ->
            if (view == null) return@forEach
            if (view.getTag(R.id.tag_ui_motion_press_attached) == true) return@forEach
            view.setTag(R.id.tag_ui_motion_press_attached, true)

            view.setOnTouchListener { v, event ->
                if (!v.isEnabled || !v.isClickable) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(pressedScale)
                            .scaleY(pressedScale)
                            .setDuration(110L)
                            .setInterpolator(sleekEaseOut)
                            .start()
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        v.animate().cancel()
                        v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(200L)
                            .setInterpolator(springOvershoot)
                            .start()
                    }
                }
                false
            }
        }
    }

    /**
     * Smoothly rolls a Rupiah amount on a TextView when values change.
     */
    fun animateCurrencyText(
        textView: TextView,
        targetAmount: Double,
        prefix: String = "",
        suffix: String = "",
        durationMs: Long = 320L
    ) {
        (textView.getTag(R.id.tag_ui_motion_value_animator) as? ValueAnimator)?.cancel()
        val previous = textView.getTag(R.id.tag_ui_motion_last_amount) as? Double
        textView.setTag(R.id.tag_ui_motion_last_amount, targetAmount)

        val formattedTarget = "$prefix${CurrencyFormatter.format(targetAmount)}$suffix"
        if (!ValueAnimator.areAnimatorsEnabled() ||
            !textView.isLaidOut ||
            previous == null ||
            abs(targetAmount - previous) < 1.0
        ) {
            textView.text = formattedTarget
            return
        }

        val startAmount = previous
        val animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = durationMs
            interpolator = sleekEaseOut
            addUpdateListener { anim ->
                val fraction = anim.animatedFraction
                val current = startAmount + (targetAmount - startAmount) * fraction
                textView.text = "$prefix${CurrencyFormatter.format(current)}$suffix"
            }
        }
        textView.setTag(R.id.tag_ui_motion_value_animator, animator)
        animator.start()
    }

    fun resetCurrencyTracking(textView: TextView) {
        (textView.getTag(R.id.tag_ui_motion_value_animator) as? ValueAnimator)?.cancel()
        textView.setTag(R.id.tag_ui_motion_value_animator, null)
        textView.setTag(R.id.tag_ui_motion_last_amount, null)
    }

    /**
     * Gentle breathing pulse to draw a new user's eye to the primary first-step CTA button.
     */
    fun startGentlePulse(view: View) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        val existing = view.getTag(R.id.tag_ui_motion_pulse_animator) as? AnimatorSet
        if (existing?.isRunning == true) return

        val scaleX = ObjectAnimator.ofFloat(view, View.SCALE_X, 1f, 1.032f, 1f).apply {
            repeatCount = ValueAnimator.INFINITE
            duration = 1600L
            interpolator = subtleEaseInOut
        }
        val scaleY = ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f, 1.032f, 1f).apply {
            repeatCount = ValueAnimator.INFINITE
            duration = 1600L
            interpolator = subtleEaseInOut
        }
        val set = AnimatorSet().apply {
            playTogether(scaleX, scaleY)
            start()
        }
        view.setTag(R.id.tag_ui_motion_pulse_animator, set)
    }

    fun stopGentlePulse(view: View?) {
        if (view == null) return
        (view.getTag(R.id.tag_ui_motion_pulse_animator) as? AnimatorSet)?.cancel()
        view.setTag(R.id.tag_ui_motion_pulse_animator, null)
        view.scaleX = 1f
        view.scaleY = 1f
    }

    /**
     * Smoothly animates a horizontal ProgressBar to [targetProgress].
     */
    fun animateProgress(progressBar: ProgressBar, targetProgress: Int, durationMs: Long = 360L) {
        val clamped = targetProgress.coerceIn(0, progressBar.max)
        if (!ValueAnimator.areAnimatorsEnabled() || !progressBar.isLaidOut) {
            progressBar.progress = clamped
            return
        }
        ObjectAnimator.ofInt(progressBar, "progress", progressBar.progress, clamped).apply {
            duration = durationMs
            interpolator = sleekEaseOut
            start()
        }
    }

    /**
     * Subtle pop bounce for state-changing icons (lock/unlock, balance visibility, reminder bell).
     */
    fun popIcon(view: View) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.animate().cancel()
        view.scaleX = 0.82f
        view.scaleY = 0.82f
        view.animate()
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(220L)
            .setInterpolator(springOvershoot)
            .start()
    }

    /**
     * Lightweight staggered fade + upward glide for RecyclerView items.
     */
    fun animateListItemEntrance(view: View, position: Int) {
        if (!ValueAnimator.areAnimatorsEnabled()) return
        view.animate().cancel()
        val delayMs = (position.coerceAtMost(6) * 24L)
        val offsetPx = 10f * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = offsetPx
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setStartDelay(delayMs)
            .setDuration(190L)
            .setInterpolator(sleekEaseOut)
            .start()
    }
}
