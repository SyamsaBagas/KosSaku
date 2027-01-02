package com.bumbuhabang.kossaku.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.graphics.Rect
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.annotation.AnimRes
import androidx.core.view.doOnPreDraw
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.transition.ChangeBounds
import androidx.transition.ChangeTransform
import androidx.transition.Fade
import androidx.transition.TransitionManager
import androidx.transition.TransitionSet
import coil.load
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.ui.view.RollingNumberTextView
import com.bumbuhabang.kossaku.util.AppPreferences
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import java.io.File
import kotlin.math.abs

/**
 * Sistem gerak (motion) terpusat KosSaku:
 * - Reduced Motion (mengikuti pengaturan in-app & sistem Android)
 * - Spring Physics (DynamicAnimation SpringAnimation)
 * - Morph Transitions (TransitionManager ChangeBounds + ChangeTransform + FAB morph)
 * - Shared Element Photo Transition (kartu -> hero detail sheet & reverse saat tutup)
 * - Stagger & Layout Animations
 * - Rolling Numbers (odometer vertikal pada RollingNumberTextView + interpolasi nominal)
 * - Exit Animations (item hapus, tutup sheet, sembunyikan elemen)
 */
object UiMotion {

    val sleekEaseOut = PathInterpolator(0.22f, 1f, 0.36f, 1f)
    val sleekEaseIn = PathInterpolator(0.4f, 0f, 1f, 1f)
    private val subtleEaseInOut = PathInterpolator(0.42f, 0f, 0.2f, 1f)

    // ==================== 1. REDUCED MOTION ====================

    /**
     * Mengembalikan `true` jika pengguna mengaktifkan Kurangi Gerakan di Pengaturan KosSaku
     * ATAU animator sistem Android dimatikan (Animator Duration Scale == 0).
     */
    fun isReducedMotion(context: Context?): Boolean {
        if (!ValueAnimator.areAnimatorsEnabled()) return true
        if (context == null) return false
        if (AppPreferences.isReducedMotion(context)) return true
        val systemScale = runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        }.getOrDefault(1f)
        return systemScale <= 0f
    }

    // ==================== 2. SPRING PHYSICS ====================

    /**
     * Menambahkan efek tekan & pantulan fisika Spring nyata (SpringAnimation) ke tombol, kartu, dan tile.
     */
    @SuppressLint("ClickableViewAccessibility")
    fun attachPressBounce(vararg views: View?, pressedScale: Float = 0.96f) {
        views.forEach { view ->
            if (view == null) return@forEach
            if (view.getTag(R.id.tag_ui_motion_press_attached) == true) return@forEach
            view.setTag(R.id.tag_ui_motion_press_attached, true)

            view.setOnTouchListener { v, event ->
                if (!v.isEnabled || !v.isClickable) return@setOnTouchListener false
                if (isReducedMotion(v.context)) return@setOnTouchListener false
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        springScaleTo(v, pressedScale, stiffness = 650f, damping = SpringForce.DAMPING_RATIO_NO_BOUNCY)
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL -> {
                        springScaleTo(v, 1f, stiffness = 420f, damping = 0.56f)
                    }
                }
                false
            }
        }
    }

    fun springScaleTo(
        view: View,
        targetScale: Float,
        stiffness: Float = 420f,
        damping: Float = 0.58f
    ) {
        if (isReducedMotion(view.context)) {
            view.scaleX = targetScale
            view.scaleY = targetScale
            return
        }
        val animX = (view.getTag(R.id.tag_ui_motion_spring_x) as? SpringAnimation)
            ?: SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale).also {
                view.setTag(R.id.tag_ui_motion_spring_x, it)
            }
        val animY = (view.getTag(R.id.tag_ui_motion_spring_y) as? SpringAnimation)
            ?: SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale).also {
                view.setTag(R.id.tag_ui_motion_spring_y, it)
            }
        animX.spring = SpringForce(targetScale).setStiffness(stiffness).setDampingRatio(damping)
        animY.spring = SpringForce(targetScale).setStiffness(stiffness).setDampingRatio(damping)
        animX.animateToFinalPosition(targetScale)
        animY.animateToFinalPosition(targetScale)
    }

    /**
     * Pantulan spring singkat untuk ikon/pill yang berubah status (mis. tab aktif, filter aktif, tombol kunci).
     */
    fun popIcon(view: View) {
        if (isReducedMotion(view.context)) {
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.scaleX = 0.86f
        view.scaleY = 0.86f
        springScaleTo(view, 1f, stiffness = 460f, damping = 0.48f)
    }

    /**
     * Meluncurkan tampilan masuk dengan fisika spring dari bawah (cocok untuk FAB atau kartu hero).
     */
    fun springEntranceFromBottom(view: View, offsetDp: Float = 24f, delayMs: Long = 0L) {
        if (isReducedMotion(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        val offsetPx = offsetDp * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = offsetPx
        view.scaleX = 0.94f
        view.scaleY = 0.94f

        view.postDelayed({
            if (!view.isAttachedToWindow) return@postDelayed
            view.animate().alpha(1f).setDuration(180L).setInterpolator(sleekEaseOut).start()
            SpringAnimation(view, DynamicAnimation.TRANSLATION_Y, 0f).apply {
                spring = SpringForce(0f)
                    .setStiffness(340f)
                    .setDampingRatio(0.68f)
                start()
            }
            springScaleTo(view, 1f, stiffness = 360f, damping = 0.65f)
        }, delayMs)
    }

    // ==================== 3. MORPH ANIMATIONS ====================

    /**
     * Memulai transisi morph halus (ChangeBounds + ChangeTransform + Fade) pada container,
     * misal saat mengubah tab Resep/Rekomendasi, form dinamis, atau pil filter.
     */
    fun beginMorphTransition(sceneRoot: ViewGroup?, durationMs: Long = 240L) {
        if (sceneRoot == null || isReducedMotion(sceneRoot.context)) return
        val transition = TransitionSet().apply {
            ordering = TransitionSet.ORDERING_TOGETHER
            addTransition(ChangeBounds())
            addTransition(ChangeTransform())
            addTransition(Fade(Fade.IN or Fade.OUT))
            duration = durationMs
            interpolator = sleekEaseOut
        }
        TransitionManager.endTransitions(sceneRoot)
        TransitionManager.beginDelayedTransition(sceneRoot, transition)
    }

    /**
     * Morph ExtendedFloatingActionButton antara bentuk pil lebar ("Tambah menu") <-> tombol bulat ("+").
     */
    fun morphExtendedFab(fab: ExtendedFloatingActionButton, expanded: Boolean) {
        if (isReducedMotion(fab.context)) {
            if (expanded && !fab.isExtended) fab.extend() else if (!expanded && fab.isExtended) fab.shrink()
            return
        }
        if (expanded && !fab.isExtended) {
            fab.extend()
            springScaleTo(fab, 1f, stiffness = 420f, damping = 0.6f)
        } else if (!expanded && fab.isExtended) {
            fab.shrink()
        }
    }

    // ==================== 4. SHARED ELEMENT TRANSITION ====================

    data class SharedBounds(
        val left: Int,
        val top: Int,
        val width: Int,
        val height: Int,
        val cornerRadiusPx: Float
    )

    fun captureSharedBounds(view: View?, cornerRadiusDp: Float = 12f): SharedBounds? {
        if (view == null || !view.isLaidOut || view.width <= 0 || view.height <= 0) return null
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        return SharedBounds(
            left = loc[0],
            top = loc[1],
            width = view.width,
            height = view.height,
            cornerRadiusPx = cornerRadiusDp * view.resources.displayMetrics.density
        )
    }

    /**
     * Menjalankan animasi Shared Element dari foto kartu menu ke foto hero di dalam BottomSheetDialog.
     */
    fun runSharedElementPhotoEnter(
        dialog: Dialog,
        sourceBounds: SharedBounds?,
        targetPhotoContainer: View,
        imageSource: String,
        targetCornerRadiusDp: Float = 16f
    ) {
        if (sourceBounds == null || isReducedMotion(targetPhotoContainer.context)) {
            targetPhotoContainer.alpha = 1f
            return
        }
        val decorView = dialog.window?.decorView as? ViewGroup ?: return
        targetPhotoContainer.alpha = 0f

        targetPhotoContainer.doOnPreDraw {
            val targetLoc = IntArray(2)
            targetPhotoContainer.getLocationOnScreen(targetLoc)
            val decorLoc = IntArray(2)
            decorView.getLocationOnScreen(decorLoc)

            val targetW = targetPhotoContainer.width
            val targetH = targetPhotoContainer.height
            if (targetW <= 0 || targetH <= 0) {
                targetPhotoContainer.alpha = 1f
                return@doOnPreDraw
            }

            val startX = (sourceBounds.left - decorLoc[0]).toFloat()
            val startY = (sourceBounds.top - decorLoc[1]).toFloat()
            val endX = (targetLoc[0] - decorLoc[0]).toFloat()
            val endY = (targetLoc[1] - decorLoc[1]).toFloat()
            val targetCornerPx = targetCornerRadiusDp * targetPhotoContainer.resources.displayMetrics.density

            val ghostCard = MaterialCardView(targetPhotoContainer.context).apply {
                radius = sourceBounds.cornerRadiusPx
                cardElevation = 10f * resources.displayMetrics.density
                strokeWidth = 0
                setCardBackgroundColor(
                    androidx.core.content.ContextCompat.getColor(context, R.color.tile_gray)
                )
                layoutParams = FrameLayout.LayoutParams(sourceBounds.width, sourceBounds.height)
                x = startX
                y = startY
            }

            val ghostImg = ImageView(targetPhotoContainer.context).apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                if (imageSource.isNotBlank()) {
                    val src: Any = if (imageSource.startsWith("http", ignoreCase = true)) {
                        imageSource
                    } else {
                        File(imageSource)
                    }
                    load(src) { crossfade(false) }
                } else {
                    setImageResource(R.drawable.ic_menu_food)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                }
            }
            ghostCard.addView(ghostImg)
            decorView.addView(ghostCard)

            ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 320L
                interpolator = sleekEaseOut
                addUpdateListener { anim ->
                    val t = anim.animatedFraction
                    ghostCard.x = startX + (endX - startX) * t
                    ghostCard.y = startY + (endY - startY) * t
                    val curW = (sourceBounds.width + (targetW - sourceBounds.width) * t).toInt().coerceAtLeast(1)
                    val curH = (sourceBounds.height + (targetH - sourceBounds.height) * t).toInt().coerceAtLeast(1)
                    val lp = ghostCard.layoutParams
                    lp.width = curW
                    lp.height = curH
                    ghostCard.layoutParams = lp
                    ghostCard.radius = sourceBounds.cornerRadiusPx + (targetCornerPx - sourceBounds.cornerRadiusPx) * t
                    ghostCard.cardElevation = (10f * (1f - t)) * targetPhotoContainer.resources.displayMetrics.density
                }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        targetPhotoContainer.alpha = 1f
                        decorView.removeView(ghostCard)
                    }

                    override fun onAnimationCancel(animation: Animator) {
                        targetPhotoContainer.alpha = 1f
                        decorView.removeView(ghostCard)
                    }
                })
                start()
            }
        }
    }

    // ==================== 5. STAGGER & LAYOUT ANIMATIONS ====================

    /**
     * Staggered entrance dengan sentuhan spring ringan untuk item RecyclerView.
     */
    fun animateListItemEntrance(view: View, position: Int) {
        if (isReducedMotion(view.context)) {
            view.alpha = 1f
            view.translationY = 0f
            view.scaleX = 1f
            view.scaleY = 1f
            return
        }
        view.animate().cancel()
        val delayMs = (position.coerceAtMost(7) * 32L)
        val offsetPx = 14f * view.resources.displayMetrics.density
        view.alpha = 0f
        view.translationY = offsetPx
        view.scaleX = 0.97f
        view.scaleY = 0.97f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .scaleX(1f)
            .scaleY(1f)
            .setStartDelay(delayMs)
            .setDuration(240L)
            .setInterpolator(sleekEaseOut)
            .start()
    }

    /**
     * Stagger vertikal untuk sekumpulan View (mis. section di dalam Detail Sheet atau baris filter).
     */
    fun animateStaggerViews(
        views: List<View?>,
        baseDelayMs: Long = 40L,
        stepDelayMs: Long = 40L,
        offsetDp: Float = 14f
    ) {
        val visibleViews = views.filterNotNull().filter { it.visibility == View.VISIBLE }
        val ctx = visibleViews.firstOrNull()?.context
        if (isReducedMotion(ctx)) {
            visibleViews.forEach {
                it.alpha = 1f
                it.translationY = 0f
            }
            return
        }
        visibleViews.forEachIndexed { idx, v ->
            v.animate().cancel()
            val offsetPx = offsetDp * v.resources.displayMetrics.density
            v.alpha = 0f
            v.translationY = offsetPx
            v.animate()
                .alpha(1f)
                .translationY(0f)
                .setStartDelay(baseDelayMs + idx * stepDelayMs)
                .setDuration(240L)
                .setInterpolator(sleekEaseOut)
                .start()
        }
    }

    /**
     * Stagger horizontal untuk carousel mini-card rekomendasi menu.
     */
    fun animateHorizontalStagger(
        views: List<View>,
        baseDelayMs: Long = 90L,
        stepDelayMs: Long = 45L
    ) {
        val ctx = views.firstOrNull()?.context
        if (isReducedMotion(ctx)) {
            views.forEach {
                it.alpha = 1f
                it.translationX = 0f
            }
            return
        }
        views.forEachIndexed { idx, v ->
            v.animate().cancel()
            val offsetPx = 20f * v.resources.displayMetrics.density
            v.alpha = 0f
            v.translationX = offsetPx
            v.animate()
                .alpha(1f)
                .translationX(0f)
                .setStartDelay(baseDelayMs + idx * stepDelayMs)
                .setDuration(240L)
                .setInterpolator(sleekEaseOut)
                .start()
        }
    }

    /**
     * Menjalankan LayoutAnimationController pada ViewGroup/RecyclerView (otomatis dilewati saat Reduced Motion).
     */
    fun runLayoutAnimation(viewGroup: ViewGroup, @AnimRes layoutAnimRes: Int = R.anim.layout_anim_menu_stagger) {
        if (isReducedMotion(viewGroup.context)) {
            viewGroup.layoutAnimation = null
            return
        }
        viewGroup.layoutAnimation = AnimationUtils.loadLayoutAnimation(viewGroup.context, layoutAnimRes)
        viewGroup.scheduleLayoutAnimation()
    }

    // ==================== 6. ROLLING NUMBERS ====================

    /**
     * Memutar angka Rupiah dengan efek rolling numbers:
     * - Jika view adalah [RollingNumberTextView], tiap digit bergulir vertikal ala odometer.
     * - Jika TextView biasa, nominal berinterpolasi mulus ke nilai baru.
     */
    fun animateCurrencyText(
        textView: TextView,
        targetAmount: Double,
        prefix: String = "",
        suffix: String = "",
        durationMs: Long = 380L
    ) {
        (textView.getTag(R.id.tag_ui_motion_value_animator) as? ValueAnimator)?.cancel()
        val previous = textView.getTag(R.id.tag_ui_motion_last_amount) as? Double
        textView.setTag(R.id.tag_ui_motion_last_amount, targetAmount)

        val formattedTarget = "$prefix${CurrencyFormatter.format(targetAmount)}$suffix"

        if (textView is RollingNumberTextView) {
            if (isReducedMotion(textView.context) || previous == null || abs(targetAmount - previous) < 1.0) {
                textView.snapText(formattedTarget)
            } else {
                textView.setRollingText(
                    newText = formattedTarget,
                    increasing = targetAmount >= previous,
                    durationMs = durationMs
                )
            }
            return
        }

        if (isReducedMotion(textView.context) ||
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
        if (textView is RollingNumberTextView) {
            textView.snapText(textView.text?.toString().orEmpty())
        }
    }

    // ==================== 7. EXIT ANIMATIONS ====================

    /**
     * Animasi keluar (geser ke kiri + mengecil + pudar) sebelum item dihapus.
     */
    fun animateItemExit(view: View?, onEnd: () -> Unit) {
        if (view == null || isReducedMotion(view.context) || !view.isAttachedToWindow) {
            onEnd()
            return
        }
        view.animate().cancel()
        val slideOutX = -28f * view.resources.displayMetrics.density
        view.animate()
            .alpha(0f)
            .translationX(slideOutX)
            .scaleX(0.94f)
            .scaleY(0.94f)
            .setDuration(190L)
            .setInterpolator(sleekEaseIn)
            .withEndAction {
                onEnd()
            }
            .start()
    }

    /**
     * Animasi keluar halus untuk menutup dialog / bottom sheet (geser turun + pudar).
     */
    fun dismissDialogWithExit(dialog: Dialog, contentView: View?, onFinished: (() -> Unit)? = null) {
        if (contentView == null || isReducedMotion(contentView.context) || !dialog.isShowing) {
            dialog.dismiss()
            onFinished?.invoke()
            return
        }
        contentView.animate().cancel()
        val dropY = 36f * contentView.resources.displayMetrics.density
        contentView.animate()
            .alpha(0f)
            .translationY(dropY)
            .setDuration(170L)
            .setInterpolator(sleekEaseIn)
            .withEndAction {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
                onFinished?.invoke()
            }
            .start()
    }

    /**
     * Animasi tampil / keluar (scale + alpha) untuk tombol kecil seperti tombol X pencarian atau badge.
     */
    fun setVisibilityAnimated(view: View, visible: Boolean) {
        val targetVis = if (visible) View.VISIBLE else View.GONE
        if (view.visibility == targetVis && (!visible || view.alpha >= 0.99f)) return
        if (isReducedMotion(view.context)) {
            view.animate().cancel()
            view.alpha = 1f
            view.scaleX = 1f
            view.scaleY = 1f
            view.visibility = targetVis
            return
        }
        view.animate().cancel()
        if (visible) {
            view.visibility = View.VISIBLE
            view.alpha = 0f
            view.scaleX = 0.78f
            view.scaleY = 0.78f
            view.animate()
                .alpha(1f)
                .setDuration(160L)
                .setInterpolator(sleekEaseOut)
                .start()
            springScaleTo(view, 1f, stiffness = 480f, damping = 0.56f)
        } else {
            view.animate()
                .alpha(0f)
                .scaleX(0.78f)
                .scaleY(0.78f)
                .setDuration(140L)
                .setInterpolator(sleekEaseIn)
                .withEndAction {
                    view.visibility = View.GONE
                    view.alpha = 1f
                    view.scaleX = 1f
                    view.scaleY = 1f
                }
                .start()
        }
    }

    // ==================== EXISTING HELPERS (NOW REDUCED-MOTION AWARE) ====================

    fun startGentlePulse(view: View) {
        if (isReducedMotion(view.context)) return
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

    fun animateProgress(progressBar: ProgressBar, targetProgress: Int, durationMs: Long = 360L) {
        val clamped = targetProgress.coerceIn(0, progressBar.max)
        if (isReducedMotion(progressBar.context) || !progressBar.isLaidOut) {
            progressBar.progress = clamped
            return
        }
        ObjectAnimator.ofInt(progressBar, "progress", progressBar.progress, clamped).apply {
            duration = durationMs
            interpolator = sleekEaseOut
            start()
        }
    }
}
