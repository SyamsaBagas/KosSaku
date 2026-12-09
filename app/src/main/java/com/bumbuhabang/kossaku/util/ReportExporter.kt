package com.bumbuhabang.kossaku.util

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.bumbuhabang.kossaku.data.local.CategoryTotal
import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.ui.transaction.TransactionAdapter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ReportExporter {

    fun buildTextSummary(
        budget: MonthlyBudget?,
        sisaUang: Double,
        jatahHarian: Double,
        spentCycle: Double,
        incomeCycle: Double,
        breakdown: List<CategoryTotal>,
        transactions: List<Transaction>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Ringkasan Keuangan KosSaku")
        sb.appendLine("==========================")
        if (budget != null) {
            val cycleLabel = CycleType.label(budget.cycleType, budget.cycleIntervalDays)
            sb.appendLine("Siklus        : $cycleLabel (kirim ${DateUtils.formatDate(budget.nextPayday)})")
            sb.appendLine("Sisa Uang     : ${CurrencyFormatter.format(sisaUang)}")
            sb.appendLine("Jatah Harian  : ${CurrencyFormatter.format(jatahHarian)}")
            sb.appendLine("Brankas       : ${CurrencyFormatter.format(budget.brankasAmount)}")
            if (budget.fixedCostAmount > 0.0) {
                sb.appendLine("Biaya Tetap   : ${CurrencyFormatter.format(budget.fixedCostAmount)}")
            }
        }
        sb.appendLine("Pengeluaran   : ${CurrencyFormatter.format(spentCycle)}")
        if (incomeCycle > 0.0) {
            sb.appendLine("Pemasukan (+) : ${CurrencyFormatter.format(incomeCycle)}")
        }

        if (breakdown.isNotEmpty() && spentCycle > 0.0) {
            sb.appendLine()
            sb.appendLine("Pengeluaran per Kategori:")
            breakdown.forEach { item ->
                val pct = ((item.total / spentCycle) * 100).toInt().coerceIn(0, 100)
                val label = TransactionAdapter.getCategoryLabel(item.category)
                sb.appendLine("- $label: ${CurrencyFormatter.format(item.total)} ($pct%)")
            }
        }

        if (transactions.isNotEmpty()) {
            sb.appendLine()
            sb.appendLine("Catatan Transaksi (${transactions.size}):")
            transactions.take(30).forEach { tx ->
                val sign = if (tx.isExpense) "-" else "+"
                val date = DateUtils.formatDateTime(tx.date)
                val cat = TransactionAdapter.getCategoryLabel(tx.category)
                sb.appendLine("- [$date] ${tx.description} ($cat): $sign${CurrencyFormatter.format(tx.amount)}")
            }
            if (transactions.size > 30) {
                sb.appendLine("... dan ${transactions.size - 30} catatan lainnya")
            }
        }
        return sb.toString().trim()
    }

    fun shareTextReport(context: Context, reportText: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Ringkasan Keuangan KosSaku")
            putExtra(Intent.EXTRA_TEXT, reportText)
        }
        context.startActivity(Intent.createChooser(intent, "Bagikan Ringkasan"))
    }

    fun exportAndShareCsv(context: Context, transactions: List<Transaction>): Boolean {
        return try {
            val dir = File(context.cacheDir, "reports")
            if (!dir.exists()) dir.mkdirs()

            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val csvFile = File(dir, "kossaku_laporan_$stamp.csv")
            val dateFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)

            val sb = StringBuilder()
            sb.appendLine("Tanggal,Tipe,Kategori,Deskripsi,Nominal")
            transactions.forEach { tx ->
                val dateStr = dateFmt.format(Date(tx.date))
                val typeStr = if (tx.isExpense) "Pengeluaran" else "Pemasukan"
                val catStr = escapeCsv(TransactionAdapter.getCategoryLabel(tx.category))
                val descStr = escapeCsv(tx.description)
                val amountStr = tx.amount.toLong().toString()
                sb.appendLine("$dateStr,$typeStr,$catStr,$descStr,$amountStr")
            }
            csvFile.writeText(sb.toString(), Charsets.UTF_8)

            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                csvFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "Laporan Transaksi KosSaku")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(null, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Export CSV KosSaku"))
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun escapeCsv(value: String): String {
        val clean = value.replace("\"", "\"\"")
        return if (clean.contains(",") || clean.contains("\"") || clean.contains("\n")) {
            "\"$clean\""
        } else {
            clean
        }
    }
}
