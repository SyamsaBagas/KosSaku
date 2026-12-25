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

class TargetViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: KosSakuRepository =
        (application as KosSakuApp).repository

    val allTargets: LiveData<List<SavingsTarget>> = repository.allTargets
    val activeTargets: LiveData<List<SavingsTarget>> = repository.activeTargets

    fun addTarget(name: String, targetAmount: Double, emoji: String) {
        viewModelScope.launch {
            repository.insertTarget(
                SavingsTarget(
                    name = name,
                    targetAmount = targetAmount,
                    iconEmoji = emoji
                )
            )
        }
    }

    fun updateTarget(
        target: SavingsTarget,
        name: String,
        targetAmount: Double,
        savedAmount: Double,
        emoji: String
    ) {
        viewModelScope.launch {
            val safeSaved = savedAmount.coerceAtLeast(0.0)
            repository.updateTarget(
                target.copy(
                    name = name,
                    targetAmount = targetAmount,
                    savedAmount = safeSaved,
                    iconEmoji = emoji,
                    isCompleted = safeSaved >= targetAmount
                )
            )
        }
    }

    fun addSaving(target: SavingsTarget, amount: Double, deductFromDailyBudget: Boolean = false) {
        viewModelScope.launch {
            val newSaved = target.savedAmount + amount
            val isCompleted = newSaved >= target.targetAmount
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
                        description = "Tabung target: ${target.name}",
                        isExpense = true
                    )
                )
            }
        }
    }

    fun deleteTarget(target: SavingsTarget) {
        viewModelScope.launch {
            repository.deleteTarget(target)
        }
    }
}
