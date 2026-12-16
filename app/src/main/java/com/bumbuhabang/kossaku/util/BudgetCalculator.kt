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

    const val DARURAT_THRESHOLD = 15_000.0
    const val WASPADA_THRESHOLD = 35_000.0

    /**
     * Penentu status & warna kartu Saku Utama berdasarkan sisa jatah hari ini ([remainingAllowance]):
     * - Merah ([FinancialStatus.DARURAT]): sisa uang habis (<= 0) atau sisa jatah < Rp 15.000
     * - Oranye ([FinancialStatus.WASPADA]): sisa jatah Rp 15.000 s/d < Rp 35.000
     * - Hijau ([FinancialStatus.SULTAN] / AMAN): sisa jatah >= Rp 35.000
     */
    fun determineStatus(
        remainingAllowance: Double,
        sisaUang: Double = remainingAllowance
    ): FinancialStatus = when {
        sisaUang <= 0.0 || remainingAllowance < DARURAT_THRESHOLD -> FinancialStatus.DARURAT
        remainingAllowance < WASPADA_THRESHOLD -> FinancialStatus.WASPADA
        else -> FinancialStatus.SULTAN
    }

    fun calculate(
        budget: MonthlyBudget,
        totalExpensesMonth: Double,
        todayExpenses: Double,
        daysUntilPayday: Int,
        elapsedDays: Int,
        expensesSinceBalanceSet: Double = totalExpensesMonth,
        incomesSinceBalanceSet: Double = 0.0,
        todayCarryOver: Double = 0.0
    ): FinancialSummary {
        val protectedTotal = budget.brankasAmount + budget.fixedCostAmount
        val rawRemaining =
            budget.currentBalance + incomesSinceBalanceSet - expensesSinceBalanceSet - protectedTotal
        val clampedRemaining = rawRemaining.coerceAtLeast(0.0)

        val safeDaysUntilPayday = daysUntilPayday.coerceAtLeast(1)

        val todayStartRemaining = (rawRemaining + todayExpenses).coerceAtLeast(0.0)
        val todayAllowance = dayAllowance(todayStartRemaining, safeDaysUntilPayday, todayCarryOver)
        val remainingToday = (todayAllowance - todayExpenses).coerceAtLeast(0.0)

        // Sisa bonus hari ini (yang belum terpakai) dicadangkan khusus untuk hari ini,
        // sehingga tidak ikut dihitung sebagai jatah harian untuk hari-hari berikutnya.
        val reservedCarryOver = todayCarryOver.coerceAtLeast(0.0).coerceAtMost(remainingToday)
        val dailyAllowance =
            ((clampedRemaining - reservedCarryOver).coerceAtLeast(0.0) / safeDaysUntilPayday)

        val safeElapsedDays = elapsedDays.coerceAtLeast(1)
        val estimatedSurvivalDays = when {
            clampedRemaining <= 0.0 -> 0
            totalExpensesMonth <= 0.0 -> safeDaysUntilPayday
            else -> {
                val avgDailySpend = (totalExpensesMonth / safeElapsedDays).coerceAtLeast(10000.0)
                (clampedRemaining / avgDailySpend).toInt().coerceAtLeast(1)
            }
        }

        val status = determineStatus(
            remainingAllowance = remainingToday,
            sisaUang = clampedRemaining
        )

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
     * Jatah untuk satu hari: sisa uang di awal hari dibagi rata ke [daysUntilPayday],
     * ditambah [carryOver] (sisa hari sebelumnya yang dipilih masuk penuh ke hari ini).
     */
    fun dayAllowance(startRemaining: Double, daysUntilPayday: Int, carryOver: Double = 0.0): Double {
        val safeStart = startRemaining.coerceAtLeast(0.0)
        val bonus = carryOver.coerceIn(0.0, safeStart)
        return (safeStart - bonus) / daysUntilPayday.coerceAtLeast(1) + bonus
    }

    /** Sisa jatah suatu hari (jatah hari itu dikurangi pengeluaran hari itu, minimal 0). */
    fun dayLeftover(
        startRemaining: Double,
        daysUntilPayday: Int,
        carryOver: Double,
        dayExpenses: Double
    ): Double = (dayAllowance(startRemaining, daysUntilPayday, carryOver) - dayExpenses).coerceAtLeast(0.0)

    /** Seluruh sisa kemarin masuk ke jatah hari [todayStart] saja. */
    fun applyLeftoverCarryToNextDay(budget: MonthlyBudget, amount: Double, todayStart: Long): MonthlyBudget =
        budget.copy(
            carryOverAmount = amount.coerceAtLeast(0.0),
            carryOverDate = todayStart,
            leftoverCheckedDay = todayStart
        )

    /** Sisa dibagi rata: cukup tandai sudah diputuskan, karena rumus jatah sudah membagi rata otomatis. */
    fun applyLeftoverSpread(budget: MonthlyBudget, todayStart: Long): MonthlyBudget =
        budget.copy(leftoverCheckedDay = todayStart)

    /** Sisa dikunci ke brankas sehingga tidak lagi dihitung sebagai uang harian. */
    fun applyLeftoverToBrankas(budget: MonthlyBudget, amount: Double, todayStart: Long): MonthlyBudget =
        budget.copy(
            brankasAmount = budget.brankasAmount + amount.coerceAtLeast(0.0),
            leftoverCheckedDay = todayStart
        )

    /** Sisa dipindah keluar dari saldo (ke target tabungan) tanpa bocor ke jatah harian. */
    fun applyLeftoverToTarget(budget: MonthlyBudget, amount: Double, todayStart: Long): MonthlyBudget =
        budget.copy(
            currentBalance = budget.currentBalance - amount.coerceAtLeast(0.0),
            leftoverCheckedDay = todayStart
        )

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
