package com.bumbuhabang.kossaku.ui.target

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.viewModelScope
import com.bumbuhabang.kossaku.KosSakuApp
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.repository.KosSakuRepository
import kotlinx.coroutines.launch

object PocketGroup {
    const val JAJAN = "Jajan"
    const val NABUNG = "Nabung"
    const val KEBUTUHAN = "Kebutuhan"
    const val DARURAT = "Darurat"
    const val HIBURAN = "Hiburan"
    const val LAINNYA = "Lainnya"

    /**
     * Memilih aksen warna/ikon berdasarkan teks tujuan manual pengguna (tanpa mengubah teks aslinya).
     */
    fun inferVisualStyle(purposeOrName: String?): String {
        val text = purposeOrName?.trim().orEmpty().lowercase()
        return when {
            text.contains("jajan") || text.contains("kopi") || text.contains("snack") || text.contains("nongkrong") -> JAJAN
            text.contains("darurat") || text.contains("jaga") || text.contains("sakit") -> DARURAT
            text.contains("hiburan") || text.contains("hobi") || text.contains("jalan") || text.contains("libur") || text.contains("game") -> HIBURAN
            text.contains("kebutuhan") || text.contains("kos") || text.contains("kuliah") || text.contains("makan") || text.contains("listrik") || text.contains("pakaian") -> KEBUTUHAN
            text.contains("nabung") || text.contains("tabung") || text.contains("impian") || text.contains("laptop") || text.contains("elektronik") || text.contains("audio") || text.contains("gadget") -> NABUNG
            else -> LAINNYA
        }
    }

    fun toTransactionCategory(purposeOrName: String?): String = when (inferVisualStyle(purposeOrName)) {
        JAJAN, HIBURAN -> "jajan"
        KEBUTUHAN -> "makan"
        else -> "lainnya"
    }
}

class TargetViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: KosSakuRepository =
        (application as KosSakuApp).repository

    val allTargets: LiveData<List<SavingsTarget>> = repository.allTargets
    val activeTargets: LiveData<List<SavingsTarget>> = repository.activeTargets

    fun addTarget(name: String, targetAmount: Double, purpose: String, initialSaved: Double = 0.0) {
        viewModelScope.launch {
            val safeSaved = initialSaved.coerceAtLeast(0.0)
            repository.insertTarget(
                SavingsTarget(
                    name = name.trim(),
                    targetAmount = targetAmount,
                    savedAmount = safeSaved,
                    iconEmoji = purpose.trim(),
                    isCompleted = targetAmount > 0.0 && safeSaved >= targetAmount
                )
            )
        }
    }

    fun updateTarget(
        target: SavingsTarget,
        name: String,
        targetAmount: Double,
        savedAmount: Double,
        purpose: String
    ) {
        viewModelScope.launch {
            val safeSaved = savedAmount.coerceAtLeast(0.0)
            repository.updateTarget(
                target.copy(
                    name = name.trim(),
                    targetAmount = targetAmount,
                    savedAmount = safeSaved,
                    iconEmoji = purpose.trim(),
                    isCompleted = targetAmount > 0.0 && safeSaved >= targetAmount
                )
            )
        }
    }

    fun addSaving(target: SavingsTarget, amount: Double, deductFromDailyBudget: Boolean = false) {
        if (amount <= 0.0) return
        viewModelScope.launch {
            val newSaved = target.savedAmount + amount
            val isCompleted = target.targetAmount > 0.0 && newSaved >= target.targetAmount
            repository.updateTarget(
                target.copy(
                    savedAmount = newSaved,
                    isCompleted = isCompleted
                )
            )
            if (deductFromDailyBudget) {
                repository.insertTransaction(
                    Transaction(
                        amount = amount,
                        category = "tabungan",
                        description = "Isi kantong: ${target.name}",
                        isExpense = true
                    )
                )
            }
        }
    }

    fun withdrawFromPocket(
        target: SavingsTarget,
        amount: Double,
        recordAsExpense: Boolean = false
    ) {
        val actual = amount.coerceIn(0.0, target.savedAmount.coerceAtLeast(0.0))
        if (actual <= 0.0) return
        viewModelScope.launch {
            val newSaved = (target.savedAmount - actual).coerceAtLeast(0.0)
            repository.updateTarget(
                target.copy(
                    savedAmount = newSaved,
                    isCompleted = target.targetAmount > 0.0 && newSaved >= target.targetAmount
                )
            )
            if (recordAsExpense) {
                repository.insertTransaction(
                    Transaction(
                        amount = actual,
                        category = PocketGroup.toTransactionCategory("${target.name} ${target.iconEmoji}"),
                        description = "Pakai kantong: ${target.name}",
                        isExpense = true
                    )
                )
            }
        }
    }

    fun transferBetweenPockets(
        fromTarget: SavingsTarget,
        toTarget: SavingsTarget,
        amount: Double
    ) {
        if (fromTarget.id == toTarget.id) return
        val actual = amount.coerceIn(0.0, fromTarget.savedAmount.coerceAtLeast(0.0))
        if (actual <= 0.0) return
        viewModelScope.launch {
            val fromNew = (fromTarget.savedAmount - actual).coerceAtLeast(0.0)
            val toNew = toTarget.savedAmount + actual
            repository.updateTarget(
                fromTarget.copy(
                    savedAmount = fromNew,
                    isCompleted = fromTarget.targetAmount > 0.0 && fromNew >= fromTarget.targetAmount
                )
            )
            repository.updateTarget(
                toTarget.copy(
                    savedAmount = toNew,
                    isCompleted = toTarget.targetAmount > 0.0 && toNew >= toTarget.targetAmount
                )
            )
        }
    }

    fun deleteTarget(target: SavingsTarget) {
        viewModelScope.launch {
            repository.deleteTarget(target)
        }
    }
}
