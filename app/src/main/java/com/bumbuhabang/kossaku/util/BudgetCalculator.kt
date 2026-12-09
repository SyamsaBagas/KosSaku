package com.bumbuhabang.kossaku.util

import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.data.model.MonthlyBudget

data class FinancialSummary(
    val sisaUang: Double,
    val jatahHarian: Double,
    val sisaHariKiriman: Int,
    val estimasiBertahan: Int,
    val spentToday: Double,
    val remainingToday: Double,
    val spentMonth: Double,
    val status: FinancialStatus
)

object BudgetCalculator {

    fun calculate(
        budget: MonthlyBudget,
        totalExpensesMonth: Double,
        todayExpenses: Double,
        daysUntilPayday: Int,
        elapsedDays: Int,
        expensesSinceBalanceSet: Double = totalExpensesMonth,
        incomesSinceBalanceSet: Double = 0.0
    ): FinancialSummary {
        val protectedTotal = budget.brankasAmount + budget.fixedCostAmount
        val rawRemaining =
            budget.currentBalance + incomesSinceBalanceSet - expensesSinceBalanceSet - protectedTotal
        val clampedRemaining = rawRemaining.coerceAtLeast(0.0)

        val safeDaysUntilPayday = daysUntilPayday.coerceAtLeast(1)
        val dailyAllowance = (clampedRemaining / safeDaysUntilPayday).coerceAtLeast(0.0)

        val todayStartRemaining = (rawRemaining + todayExpenses).coerceAtLeast(0.0)
        val todayAllowance = todayStartRemaining / safeDaysUntilPayday
        val remainingToday = (todayAllowance - todayExpenses).coerceAtLeast(0.0)

        val safeElapsedDays = elapsedDays.coerceAtLeast(1)
        val estimatedSurvivalDays = when {
            clampedRemaining <= 0.0 -> 0
            totalExpensesMonth <= 0.0 -> safeDaysUntilPayday
            else -> {
                val avgDailySpend = (totalExpensesMonth / safeElapsedDays).coerceAtLeast(10000.0)
                (clampedRemaining / avgDailySpend).toInt().coerceAtLeast(1)
            }
        }

        val status = when {
            clampedRemaining <= 0.0 ||
                dailyAllowance < 15000.0 ||
                (totalExpensesMonth > 0.0 && estimatedSurvivalDays < (safeDaysUntilPayday / 2.0)) ->
                FinancialStatus.DARURAT
            dailyAllowance < 35000.0 ||
                (totalExpensesMonth > 0.0 && estimatedSurvivalDays < safeDaysUntilPayday) ->
                FinancialStatus.WASPADA
            else -> FinancialStatus.SULTAN
        }

        return FinancialSummary(
            sisaUang = clampedRemaining,
            jatahHarian = dailyAllowance,
            sisaHariKiriman = safeDaysUntilPayday,
            estimasiBertahan = estimatedSurvivalDays,
            spentToday = todayExpenses,
            remainingToday = remainingToday,
            spentMonth = totalExpensesMonth,
            status = status
        )
    }

    /**
     * Safely transfers [budget.brankasAmount] out of the budget's brankas (e.g. into a SavingsTarget)
     * without leaking the moved amount back into daily spendable money.
     */
    fun applyBrankasTransferOut(budget: MonthlyBudget): MonthlyBudget {
        val moved = budget.brankasAmount.coerceAtLeast(0.0)
        return budget.copy(
            brankasAmount = 0.0,
            currentBalance = budget.currentBalance - moved
        )
    }
}
