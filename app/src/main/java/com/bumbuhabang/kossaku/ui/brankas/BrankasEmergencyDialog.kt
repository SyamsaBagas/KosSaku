package com.bumbuhabang.kossaku.ui.brankas

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText

object BrankasEmergencyDialog {

    /**
     * Dialog otomatis saat pengguna mencatat pengeluaran baru namun sisa uang saku sudah habis
     * atau tidak mencukupi sementara di Brankas masih tersedia dana cadangan.
     */
    fun showShortfallPrompt(
        context: Context,
        expenseDesc: String,
        expenseAmount: Double,
        totalSpendable: Double,
        availableBrankas: Double,
        onCoverFromBrankas: (coverAmount: Double) -> Unit,
        onOpenCustomDisburse: (suggestedAmount: Double) -> Unit,
        onRecordAnyway: () -> Unit
    ) {
        val safeSpendable = totalSpendable.coerceAtLeast(0.0)
        val shortfall = (expenseAmount - safeSpendable).coerceAtLeast(0.0)
        val coverAmount = minOf(shortfall, availableBrankas)

        val title = if (safeSpendable <= 0.0) {
            "Uang Saku Habis"
        } else {
            "Uang Saku Tidak Cukup"
        }

        val highlightLabel = if (safeSpendable <= 0.0) {
            "Saldo Brankas Tersedia"
        } else {
            "Kekurangan untuk \"$expenseDesc\""
        }
        val highlightValue = if (safeSpendable <= 0.0) {
            CurrencyFormatter.format(availableBrankas)
        } else {
            CurrencyFormatter.format(shortfall)
        }

        val message = buildString {
            if (safeSpendable <= 0.0) {
                append("Uang sakumu saat ini Rp 0, tapi masih ada dana cadangan di Brankas.\n\n")
            } else {
                append("Sisa uang sakumu tinggal ")
                append(CurrencyFormatter.format(safeSpendable))
                append(" untuk pengeluaran ")
                append(CurrencyFormatter.format(expenseAmount))
                append(".\n\n")
            }
            if (availableBrankas >= shortfall) {
                append("Ambil ")
                append(CurrencyFormatter.format(coverAmount))
                append(" dari Brankas untuk menutup pengeluaran ini?")
            } else {
                append("Dana Brankas (")
                append(CurrencyFormatter.format(availableBrankas))
                append(") hanya cukup menutup sebagian. Pakai seluruh sisa Brankas?")
            }
        }

        KosSakuDialog.showConfirm(
            context = context,
            title = title,
            message = message,
            iconRes = R.drawable.ic_warning_triangle,
            tone = KosSakuDialog.Tone.WARNING,
            highlightLabel = highlightLabel,
            highlightValue = highlightValue,
            positiveText = "Pakai Brankas (${CurrencyFormatter.format(coverAmount)})",
            onPositive = { onCoverFromBrankas(coverAmount) },
            neutralText = "Cairkan Nominal Lain",
            onNeutral = { onOpenCustomDisburse(shortfall) },
            negativeText = "Catat Tanpa Brankas",
            onNegative = { onRecordAnyway() },
            forceStacked = true
        )
    }

    /**
     * Bottom sheet untuk mencairkan sejumlah dana dari Brankas kembali ke Saku Utama
     * (bisa dialokasikan penuh ke jatah hari ini atau dibagi rata ke sisa hari siklus).
     */
    fun showDisburseDialog(
        context: Context,
        availableBrankas: Double,
        isBrankasLocked: Boolean,
        suggestedAmount: Double? = null,
        onConfirm: (amount: Double, mode: BudgetCalculator.BrankasDisbursementMode) -> Unit
    ) {
        if (availableBrankas <= 0.0) {
            Toast.makeText(context, "Belum ada dana di Brankas", Toast.LENGTH_SHORT).show()
            return
        }

        val sheet = BottomSheetDialog(context, R.style.ThemeOverlay_KosSaku_BottomSheetDialog)
        val view = LayoutInflater.from(context).inflate(R.layout.dialog_brankas_disburse, null)
        sheet.setContentView(view)
        sheet.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        sheet.behavior.skipCollapsed = true

        val tvBalance = view.findViewById<TextView>(R.id.tvDisburseAvailableBalance)
        val tvLockNotice = view.findViewById<TextView>(R.id.tvDisburseLockNotice)
        val etAmount = view.findViewById<TextInputEditText>(R.id.etDisburseAmount)
        val chip25k = view.findViewById<Chip>(R.id.chipDisburse25k)
        val chip50k = view.findViewById<Chip>(R.id.chipDisburse50k)
        val chip100k = view.findViewById<Chip>(R.id.chipDisburse100k)
        val chipAll = view.findViewById<Chip>(R.id.chipDisburseAll)
        val cardModeToday = view.findViewById<LinearLayout>(R.id.cardModeToday)
        val cardModeSpread = view.findViewById<LinearLayout>(R.id.cardModeSpread)
        val ivTodayCheck = view.findViewById<ImageView>(R.id.ivModeTodayCheck)
        val ivSpreadCheck = view.findViewById<ImageView>(R.id.ivModeSpreadCheck)
        val btnClose = view.findViewById<ImageButton>(R.id.btnCloseDisburseSheet)
        val btnCancel = view.findViewById<MaterialButton>(R.id.btnCancelDisburse)
        val btnConfirm = view.findViewById<MaterialButton>(R.id.btnConfirmDisburse)

        tvBalance.text = CurrencyFormatter.format(availableBrankas)
        tvLockNotice.visibility = if (isBrankasLocked) View.VISIBLE else View.GONE

        val defaultVal = (suggestedAmount?.takeIf { it > 0.0 } ?: minOf(50_000.0, availableBrankas))
            .coerceAtMost(availableBrankas)
        val formattedDefault = CurrencyFormatter.formatPlainNumber(defaultVal)
        etAmount.setText(formattedDefault)
        etAmount.setSelection(formattedDefault.length)
        CurrencyFormatter.attachThousandSeparator(etAmount)

        fun setInputValue(value: Double) {
            val txt = CurrencyFormatter.formatPlainNumber(value)
            etAmount.setText(txt)
            etAmount.setSelection(txt.length)
        }

        chip25k.visibility = if (25_000.0 < availableBrankas) View.VISIBLE else View.GONE
        chip50k.visibility = if (50_000.0 < availableBrankas) View.VISIBLE else View.GONE
        chip100k.visibility = if (100_000.0 < availableBrankas) View.VISIBLE else View.GONE
        chipAll.text = "Semua (${CurrencyFormatter.format(availableBrankas)})"

        chip25k.setOnClickListener { setInputValue(25_000.0) }
        chip50k.setOnClickListener { setInputValue(50_000.0) }
        chip100k.setOnClickListener { setInputValue(100_000.0) }
        chipAll.setOnClickListener { setInputValue(availableBrankas) }

        var selectedMode = BudgetCalculator.BrankasDisbursementMode.FOR_TODAY
        fun renderModeSelection() {
            val isToday = selectedMode == BudgetCalculator.BrankasDisbursementMode.FOR_TODAY
            cardModeToday.setBackgroundResource(
                if (isToday) R.drawable.bg_ks_picker_item_selected else R.drawable.bg_ks_picker_item
            )
            cardModeSpread.setBackgroundResource(
                if (!isToday) R.drawable.bg_ks_picker_item_selected else R.drawable.bg_ks_picker_item
            )
            ivTodayCheck.visibility = if (isToday) View.VISIBLE else View.INVISIBLE
            ivSpreadCheck.visibility = if (!isToday) View.VISIBLE else View.INVISIBLE
        }
        renderModeSelection()

        cardModeToday.setOnClickListener {
            selectedMode = BudgetCalculator.BrankasDisbursementMode.FOR_TODAY
            renderModeSelection()
            UiMotion.popIcon(ivTodayCheck)
        }
        cardModeSpread.setOnClickListener {
            selectedMode = BudgetCalculator.BrankasDisbursementMode.SPREAD_EVENLY
            renderModeSelection()
            UiMotion.popIcon(ivSpreadCheck)
        }

        UiMotion.attachPressBounce(cardModeToday, cardModeSpread, btnCancel, btnConfirm)
        btnClose.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }
        btnCancel.setOnClickListener { UiMotion.dismissDialogWithExit(sheet, view) }

        btnConfirm.setOnClickListener {
            val amount = CurrencyFormatter.parsePlainNumber(etAmount.text?.toString()) ?: 0.0
            when {
                amount <= 0.0 -> {
                    Toast.makeText(context, "Masukkan nominal yang valid", Toast.LENGTH_SHORT).show()
                }
                amount > availableBrankas -> {
                    Toast.makeText(
                        context,
                        "Nominal melebihi saldo Brankas (${CurrencyFormatter.format(availableBrankas)})",
                        Toast.LENGTH_LONG
                    ).show()
                }
                else -> {
                    sheet.dismiss()
                    onConfirm(amount, selectedMode)
                }
            }
        }

        sheet.show()
    }
}
