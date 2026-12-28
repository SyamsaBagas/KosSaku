package com.bumbuhabang.kossaku.ui.brankas

import android.content.Context
import android.text.InputType
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.CurrencyFormatter
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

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
            "Uang Saku Habis (Rp 0)"
        } else {
            "Uang Saku Tidak Cukup"
        }

        val message = buildString {
            if (safeSpendable <= 0.0) {
                append("Uang sakumu saat ini sudah habis, tapi masih ada ")
                append(CurrencyFormatter.format(availableBrankas))
                append(" di Brankas.\n\n")
            } else {
                append("Sisa uang sakumu tinggal ")
                append(CurrencyFormatter.format(safeSpendable))
                append(", kurang ")
                append(CurrencyFormatter.format(shortfall))
                append(" untuk \"")
                append(expenseDesc)
                append("\" (")
                append(CurrencyFormatter.format(expenseAmount))
                append(").\n\n")
            }
            if (availableBrankas >= shortfall) {
                append("Ambil ")
                append(CurrencyFormatter.format(coverAmount))
                append(" dari Brankas untuk membayar pengeluaran ini?")
            } else {
                append("Dana Brankas (")
                append(CurrencyFormatter.format(availableBrankas))
                append(") hanya cukup menutup sebagian. Pakai seluruh sisa Brankas?")
            }
        }

        MaterialAlertDialogBuilder(context)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("Pakai Brankas (${CurrencyFormatter.format(coverAmount)})") { _, _ ->
                onCoverFromBrankas(coverAmount)
            }
            .setNeutralButton("Cairkan Lebih") { _, _ ->
                onOpenCustomDisburse(shortfall)
            }
            .setNegativeButton("Tanpa Brankas") { _, _ ->
                onRecordAnyway()
            }
            .show()
    }

    /**
     * Dialog untuk mencairkan sejumlah dana dari Brankas kembali ke Saku Utama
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

        val density = context.resources.displayMetrics.density
        val padH = (22 * density).toInt()
        val padTop = (8 * density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padTop, padH, 0)
        }

        val infoText = TextView(context).apply {
            text = buildString {
                append("Saldo Brankas tersedia: ")
                append(CurrencyFormatter.format(availableBrankas))
                if (isBrankasLocked) {
                    append("\n(Brankas sedang terkunci — pencairan darurat akan langsung masuk ke Saku Utama)")
                }
            }
            textSize = 12.5f
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
        }
        root.addView(infoText)

        val tilAmount = TextInputLayout(context).apply {
            hint = "Nominal yang ingin dipakai"
            prefixText = "Rp "
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (12 * density).toInt()
            layoutParams = lp
        }
        val etAmount = TextInputEditText(tilAmount.context).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            maxLines = 1
        }
        tilAmount.addView(etAmount)
        root.addView(tilAmount)

        val defaultVal = (suggestedAmount?.takeIf { it > 0.0 } ?: minOf(50_000.0, availableBrankas))
            .coerceAtMost(availableBrankas)
        val formattedDefault = CurrencyFormatter.formatPlainNumber(defaultVal)
        etAmount.setText(formattedDefault)
        etAmount.setSelection(formattedDefault.length)
        CurrencyFormatter.attachThousandSeparator(etAmount)

        // Quick-pick nominal chips
        val quickScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (6 * density).toInt()
            layoutParams = lp
        }
        val quickChipGroup = ChipGroup(context).apply {
            isSingleLine = true
        }
        val presets = listOf(25_000.0 to "25 Rb", 50_000.0 to "50 Rb", 100_000.0 to "100 Rb")
            .filter { it.first < availableBrankas }
        presets.forEach { (nom, label) ->
            val chip = Chip(context).apply {
                text = label
                setOnClickListener {
                    val txt = CurrencyFormatter.formatPlainNumber(nom)
                    etAmount.setText(txt)
                    etAmount.setSelection(txt.length)
                }
            }
            quickChipGroup.addView(chip)
        }
        val chipAll = Chip(context).apply {
            text = "Semua (${CurrencyFormatter.format(availableBrankas)})"
            setOnClickListener {
                val txt = CurrencyFormatter.formatPlainNumber(availableBrankas)
                etAmount.setText(txt)
                etAmount.setSelection(txt.length)
            }
        }
        quickChipGroup.addView(chipAll)
        quickScroll.addView(quickChipGroup)
        root.addView(quickScroll)

        val modeLabel = TextView(context).apply {
            text = "Alokasikan dana ke:"
            textSize = 12f
            setTextColor(ContextCompat.getColor(context, R.color.text_secondary))
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (12 * density).toInt()
            layoutParams = lp
        }
        root.addView(modeLabel)

        val modeGroup = ChipGroup(context).apply {
            isSingleSelection = true
            isSelectionRequired = true
            val lp = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            lp.topMargin = (4 * density).toInt()
            layoutParams = lp
        }
        val chipToday = Chip(context).apply {
            id = android.view.View.generateViewId()
            text = "Jatah Hari Ini"
            isCheckable = true
            isChecked = true
        }
        val chipSpread = Chip(context).apply {
            id = android.view.View.generateViewId()
            text = "Bagi Rata Sisa Hari"
            isCheckable = true
        }
        modeGroup.addView(chipToday)
        modeGroup.addView(chipSpread)
        root.addView(modeGroup)

        MaterialAlertDialogBuilder(context)
            .setTitle("Pakai Dana Brankas")
            .setView(root)
            .setNegativeButton(R.string.batal, null)
            .setPositiveButton("Cairkan ke Saku") { _, _ ->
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
                        val mode = if (modeGroup.checkedChipId == chipSpread.id) {
                            BudgetCalculator.BrankasDisbursementMode.SPREAD_EVENLY
                        } else {
                            BudgetCalculator.BrankasDisbursementMode.FOR_TODAY
                        }
                        onConfirm(amount, mode)
                    }
                }
            }
            .show()
    }
}
