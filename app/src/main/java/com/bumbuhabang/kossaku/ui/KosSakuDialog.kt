package com.bumbuhabang.kossaku.ui

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.bumbuhabang.kossaku.R
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

/**
 * Sistem Pop-up terpusat KosSaku:
 * - [showConfirm]: Modal konfirmasi / peringatan / info bergaya kartu modern dengan badge ikon,
 *   kotak sorotan nominal/info opsional, serta tombol pil adaptif (1, 2 sejajar, atau 3 bertumpuk).
 * - [showPicker]: Action / Choice Bottom Sheet bergaya kartu interaktif (menggantikan list teks polos).
 * - [showTextInput]: Input Bottom Sheet rapi untuk ubah data teks.
 */
object KosSakuDialog {

    enum class Tone {
        PRIMARY,
        WARNING,
        DANGER,
        INFO
    }

    data class PickerOption(
        val title: String,
        val subtitle: String? = null,
        val badgeText: String? = null,
        @DrawableRes val iconRes: Int = R.drawable.ic_wallet,
        val tone: Tone = Tone.PRIMARY,
        val isSelected: Boolean = false,
        val onClick: () -> Unit
    )

    private data class ToneColors(
        val badgeBg: Int,
        val iconTint: Int,
        val primaryButtonBg: Int,
        val primaryButtonText: Int
    )

    private fun resolveToneColors(context: Context, tone: Tone): ToneColors {
        return when (tone) {
            Tone.PRIMARY -> ToneColors(
                badgeBg = ContextCompat.getColor(context, R.color.ks_green_50),
                iconTint = ContextCompat.getColor(context, R.color.wondr_orange),
                primaryButtonBg = ContextCompat.getColor(context, R.color.primary),
                primaryButtonText = ContextCompat.getColor(context, R.color.white)
            )
            Tone.WARNING -> ToneColors(
                badgeBg = ContextCompat.getColor(context, R.color.ks_warn_soft),
                iconTint = ContextCompat.getColor(context, R.color.ks_warn_text),
                primaryButtonBg = ContextCompat.getColor(context, R.color.primary),
                primaryButtonText = ContextCompat.getColor(context, R.color.white)
            )
            Tone.DANGER -> ToneColors(
                badgeBg = ContextCompat.getColor(context, R.color.ks_danger_soft),
                iconTint = ContextCompat.getColor(context, R.color.ks_danger),
                primaryButtonBg = ContextCompat.getColor(context, R.color.ks_danger),
                primaryButtonText = ContextCompat.getColor(context, R.color.white)
            )
            Tone.INFO -> ToneColors(
                badgeBg = ContextCompat.getColor(context, R.color.ks_pocket_kebutuhan_bg),
                iconTint = ContextCompat.getColor(context, R.color.ks_pocket_kebutuhan_fg),
                primaryButtonBg = ContextCompat.getColor(context, R.color.primary),
                primaryButtonText = ContextCompat.getColor(context, R.color.white)
            )
        }
    }

    fun showConfirm(
        context: Context,
        title: String,
        message: String,
        @DrawableRes iconRes: Int = R.drawable.ic_info_circle,
        tone: Tone = Tone.PRIMARY,
        highlightLabel: String? = null,
        highlightValue: String? = null,
        positiveText: String = context.getString(R.string.simpan),
        onPositive: (() -> Unit)? = null,
        negativeText: String? = context.getString(R.string.batal),
        onNegative: (() -> Unit)? = null,
        neutralText: String? = null,
        onNeutral: (() -> Unit)? = null,
        cancelable: Boolean = true,
        forceStacked: Boolean = false
    ): Dialog {
        val dialog = Dialog(context, R.style.ThemeOverlay_KosSaku_AlertDialog)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_ks_confirm, null)
        dialog.setContentView(view)
        dialog.setCancelable(cancelable)
        dialog.setCanceledOnTouchOutside(cancelable)

        val colors = resolveToneColors(context, tone)

        val frameIcon = view.findViewById<FrameLayout>(R.id.frameConfirmIconBadge)
        val ivIcon = view.findViewById<ImageView>(R.id.ivConfirmIcon)
        val tvTitle = view.findViewById<TextView>(R.id.tvConfirmTitle)
        val boxHighlight = view.findViewById<LinearLayout>(R.id.boxConfirmHighlight)
        val tvHighlightLabel = view.findViewById<TextView>(R.id.tvConfirmHighlightLabel)
        val tvHighlightValue = view.findViewById<TextView>(R.id.tvConfirmHighlightValue)
        val tvMessage = view.findViewById<TextView>(R.id.tvConfirmMessage)

        frameIcon.backgroundTintList = ColorStateList.valueOf(colors.badgeBg)
        ivIcon.setImageResource(iconRes)
        ivIcon.imageTintList = ColorStateList.valueOf(colors.iconTint)

        tvTitle.text = title
        if (message.isBlank()) {
            tvMessage.visibility = View.GONE
        } else {
            tvMessage.visibility = View.VISIBLE
            tvMessage.text = message
        }

        if (!highlightValue.isNullOrBlank()) {
            boxHighlight.visibility = View.VISIBLE
            tvHighlightValue.text = highlightValue
            tvHighlightValue.setTextColor(
                if (tone == Tone.DANGER) colors.iconTint
                else ContextCompat.getColor(context, R.color.on_surface)
            )
            if (!highlightLabel.isNullOrBlank()) {
                tvHighlightLabel.visibility = View.VISIBLE
                tvHighlightLabel.text = highlightLabel
            } else {
                tvHighlightLabel.visibility = View.GONE
            }
        } else {
            boxHighlight.visibility = View.GONE
        }

        val actionsRow = view.findViewById<LinearLayout>(R.id.layoutConfirmActionsRow)
        val actionsStack = view.findViewById<LinearLayout>(R.id.layoutConfirmActionsStack)

        val useStacked = forceStacked ||
            !neutralText.isNullOrBlank() ||
            positiveText.length > 18

        if (useStacked) {
            actionsRow.visibility = View.GONE
            actionsStack.visibility = View.VISIBLE

            val btnPrimary = view.findViewById<MaterialButton>(R.id.btnConfirmPrimaryStack)
            val btnNeutral = view.findViewById<MaterialButton>(R.id.btnConfirmNeutralStack)
            val btnNegative = view.findViewById<MaterialButton>(R.id.btnConfirmNegativeStack)

            btnPrimary.text = positiveText
            btnPrimary.backgroundTintList = ColorStateList.valueOf(colors.primaryButtonBg)
            btnPrimary.setTextColor(colors.primaryButtonText)
            btnPrimary.setOnClickListener {
                dialog.dismiss()
                onPositive?.invoke()
            }

            if (!neutralText.isNullOrBlank()) {
                btnNeutral.visibility = View.VISIBLE
                btnNeutral.text = neutralText
                btnNeutral.setOnClickListener {
                    dialog.dismiss()
                    onNeutral?.invoke()
                }
            } else {
                btnNeutral.visibility = View.GONE
            }

            if (!negativeText.isNullOrBlank()) {
                btnNegative.visibility = View.VISIBLE
                btnNegative.text = negativeText
                btnNegative.setOnClickListener {
                    dialog.dismiss()
                    onNegative?.invoke()
                }
            } else {
                btnNegative.visibility = View.GONE
            }

            UiMotion.attachPressBounce(btnPrimary, btnNeutral, btnNegative)
        } else {
            actionsRow.visibility = View.VISIBLE
            actionsStack.visibility = View.GONE

            val btnNegative = view.findViewById<MaterialButton>(R.id.btnConfirmNegativeRow)
            val btnPositive = view.findViewById<MaterialButton>(R.id.btnConfirmPositiveRow)

            btnPositive.text = positiveText
            btnPositive.backgroundTintList = ColorStateList.valueOf(colors.primaryButtonBg)
            btnPositive.setTextColor(colors.primaryButtonText)
            btnPositive.setOnClickListener {
                dialog.dismiss()
                onPositive?.invoke()
            }

            if (!negativeText.isNullOrBlank()) {
                btnNegative.visibility = View.VISIBLE
                btnNegative.text = negativeText
                btnNegative.setOnClickListener {
                    dialog.dismiss()
                    onNegative?.invoke()
                }
            } else {
                btnNegative.visibility = View.GONE
            }

            UiMotion.attachPressBounce(btnPositive, btnNegative)
        }

        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setGravity(Gravity.CENTER)
            val horizontalMarginPx = (24 * context.resources.displayMetrics.density).toInt()
            val screenWidth = context.resources.displayMetrics.widthPixels
            val maxDialogWidth = (420 * context.resources.displayMetrics.density).toInt()
            val targetWidth = minOf(screenWidth - (horizontalMarginPx * 2), maxDialogWidth)
            setLayout(targetWidth, ViewGroup.LayoutParams.WRAP_CONTENT)
            if (UiMotion.isReducedMotion(context)) {
                setWindowAnimations(0)
            } else {
                setWindowAnimations(R.style.Animation_KosSaku_Dialog)
            }
        }

        dialog.show()
        UiMotion.popIcon(frameIcon)
        return dialog
    }

    fun showPicker(
        context: Context,
        title: String,
        subtitle: String? = null,
        @DrawableRes headerIconRes: Int = R.drawable.ic_wallet,
        headerTone: Tone = Tone.PRIMARY,
        options: List<PickerOption>,
        footerButtonText: String? = null,
        onFooterClick: (() -> Unit)? = null,
        cancelable: Boolean = true
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(context, R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_ks_picker, null)
        sheet.setContentView(view)
        sheet.setCancelable(cancelable)
        sheet.setCanceledOnTouchOutside(cancelable)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val headerColors = resolveToneColors(context, headerTone)
        val frameBadge = view.findViewById<FrameLayout>(R.id.framePickerHeaderBadge)
        val ivHeader = view.findViewById<ImageView>(R.id.ivPickerHeaderIcon)
        val tvTitle = view.findViewById<TextView>(R.id.tvPickerTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvPickerSubtitle)
        val btnClose = view.findViewById<ImageButton>(R.id.btnClosePickerSheet)
        val container = view.findViewById<LinearLayout>(R.id.containerPickerOptions)
        val btnFooter = view.findViewById<MaterialButton>(R.id.btnPickerFooterAction)

        frameBadge.backgroundTintList = ColorStateList.valueOf(headerColors.badgeBg)
        ivHeader.setImageResource(headerIconRes)
        ivHeader.imageTintList = ColorStateList.valueOf(headerColors.iconTint)

        tvTitle.text = title
        if (!subtitle.isNullOrBlank()) {
            tvSubtitle.visibility = View.VISIBLE
            tvSubtitle.text = subtitle
        } else {
            tvSubtitle.visibility = View.GONE
        }

        if (cancelable) {
            btnClose.visibility = View.VISIBLE
            btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        } else {
            btnClose.visibility = View.GONE
        }

        val inflater = LayoutInflater.from(context)
        val optionViews = mutableListOf<View>()
        options.forEach { opt ->
            val itemView = inflater.inflate(R.layout.item_ks_picker_option, container, false)
            val optColors = resolveToneColors(context, opt.tone)

            val rootCard = itemView.findViewById<LinearLayout>(R.id.cardPickerOptionRoot)
            val iconBadge = itemView.findViewById<FrameLayout>(R.id.frameOptionIconBadge)
            val ivIcon = itemView.findViewById<ImageView>(R.id.ivOptionIcon)
            val tvOptTitle = itemView.findViewById<TextView>(R.id.tvOptionTitle)
            val tvOptSub = itemView.findViewById<TextView>(R.id.tvOptionSubtitle)
            val tvOptBadge = itemView.findViewById<TextView>(R.id.tvOptionBadge)
            val ivTrailing = itemView.findViewById<ImageView>(R.id.ivOptionTrailing)

            rootCard.setBackgroundResource(
                if (opt.isSelected) R.drawable.bg_ks_picker_item_selected
                else R.drawable.bg_ks_picker_item
            )
            iconBadge.backgroundTintList = ColorStateList.valueOf(optColors.badgeBg)
            ivIcon.setImageResource(opt.iconRes)
            ivIcon.imageTintList = ColorStateList.valueOf(optColors.iconTint)

            tvOptTitle.text = opt.title
            if (opt.tone == Tone.DANGER) {
                tvOptTitle.setTextColor(ContextCompat.getColor(context, R.color.ks_danger))
            }

            if (!opt.subtitle.isNullOrBlank()) {
                tvOptSub.visibility = View.VISIBLE
                tvOptSub.text = opt.subtitle
            } else {
                tvOptSub.visibility = View.GONE
            }

            if (!opt.badgeText.isNullOrBlank()) {
                tvOptBadge.visibility = View.VISIBLE
                tvOptBadge.text = opt.badgeText
            } else {
                tvOptBadge.visibility = View.GONE
            }

            if (opt.isSelected) {
                ivTrailing.setImageResource(R.drawable.ic_check)
                ivTrailing.imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.wondr_orange)
                )
            } else {
                ivTrailing.setImageResource(R.drawable.ic_chevron_right)
                ivTrailing.imageTintList = ColorStateList.valueOf(
                    ContextCompat.getColor(context, R.color.text_tertiary)
                )
            }

            UiMotion.attachPressBounce(rootCard)
            rootCard.setOnClickListener {
                sheet.dismiss()
                opt.onClick()
            }

            container.addView(itemView)
            optionViews.add(itemView)
        }

        if (!footerButtonText.isNullOrBlank()) {
            btnFooter.visibility = View.VISIBLE
            btnFooter.text = footerButtonText
            UiMotion.attachPressBounce(btnFooter)
            btnFooter.setOnClickListener {
                UiMotion.dismissDialogWithExit(sheet, view) {
                    onFooterClick?.invoke()
                }
            }
        } else {
            btnFooter.visibility = View.GONE
        }

        sheet.show()
        UiMotion.animateStaggerViews(optionViews, baseDelayMs = 35L, stepDelayMs = 30L, offsetDp = 10f)
        return sheet
    }

    fun showTextInput(
        context: Context,
        title: String,
        subtitle: String? = null,
        hint: String,
        initialValue: String,
        inputType: Int,
        @DrawableRes iconRes: Int = R.drawable.ic_edit,
        onSave: (String) -> Unit
    ): BottomSheetDialog {
        val sheet = BottomSheetDialog(context, R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_ks_input, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val ivIcon = view.findViewById<ImageView>(R.id.ivInputSheetIcon)
        val tvTitle = view.findViewById<TextView>(R.id.tvInputSheetTitle)
        val tvSubtitle = view.findViewById<TextView>(R.id.tvInputSheetSubtitle)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseInputSheet)
        val til = view.findViewById<TextInputLayout>(R.id.tilInputSheet)
        val et = view.findViewById<TextInputEditText>(R.id.etInputSheet)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelInputSheet)
        val btnSave = view.findViewById<MaterialButton>(R.id.btnSaveInputSheet)

        ivIcon.setImageResource(iconRes)
        tvTitle.text = title
        if (!subtitle.isNullOrBlank()) {
            tvSubtitle.visibility = View.VISIBLE
            tvSubtitle.text = subtitle
        } else {
            tvSubtitle.visibility = View.GONE
        }

        til.hint = hint
        et.inputType = inputType
        et.setText(initialValue)
        et.setSelection(initialValue.length)

        UiMotion.attachPressBounce(btnCancel, btnSave)
        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnSave.setOnClickListener {
            val value = et.text?.toString()?.trim().orEmpty()
            sheet.dismiss()
            onSave(value)
        }

        sheet.show()
        et.requestFocus()
        return sheet
    }
}
