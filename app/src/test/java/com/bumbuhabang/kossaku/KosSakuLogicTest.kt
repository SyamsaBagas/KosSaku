package com.bumbuhabang.kossaku

import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.MenuDataProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KosSakuLogicTest {

    private fun sampleBudget(
        total: Double = 1_500_000.0,
        current: Double = total,
        brankas: Double = 300_000.0,
        fixedCost: Double = 0.0,
        cycleType: String = CycleType.BULANAN,
        intervalDays: Int = 30,
        nextPayday: Long = System.currentTimeMillis() + 30L * 24 * 60 * 60 * 1000
    ) = MonthlyBudget(
        totalBudget = total,
        currentBalance = current,
        brankasAmount = brankas,
        fixedCostAmount = fixedCost,
        cycleType = cycleType,
        cycleIntervalDays = intervalDays,
        month = 11,
        year = 2026,
        nextPayday = nextPayday
    )

    @Test
    fun calculate_sultanStatusWhenAllowanceHigh() {
        val summary = BudgetCalculator.calculate(
            budget = sampleBudget(total = 2_000_000.0, brankas = 200_000.0),
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 30,
            elapsedDays = 1
        )
        assertEquals(1_800_000.0, summary.sisaUang, 0.01)
        assertEquals(60_000.0, summary.jatahHarian, 0.01)
        assertEquals(30, summary.estimasiBertahan)
        assertEquals(FinancialStatus.SULTAN, summary.status)
    }

    @Test
    fun calculate_waspadaStatusWhenAllowanceModerate() {
        val summary = BudgetCalculator.calculate(
            budget = sampleBudget(total = 1_000_000.0, brankas = 250_000.0),
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 30,
            elapsedDays = 1
        )
        assertEquals(25_000.0, summary.jatahHarian, 0.01)
        assertEquals(FinancialStatus.WASPADA, summary.status)
    }

    @Test
    fun calculate_daruratStatusWhenAllowanceVeryLow() {
        val summary = BudgetCalculator.calculate(
            budget = sampleBudget(total = 1_000_000.0, brankas = 200_000.0),
            totalExpensesMonth = 650_000.0,
            todayExpenses = 50_000.0,
            daysUntilPayday = 15,
            elapsedDays = 15
        )
        assertEquals(150_000.0, summary.sisaUang, 0.01)
        assertEquals(10_000.0, summary.jatahHarian, 0.01)
        assertEquals(FinancialStatus.DARURAT, summary.status)
    }

    @Test
    fun calculate_midCycleUsesCurrentBalanceAccurately() {
        // Kiriman rutin Rp 2.000.000/bulan, tapi baru mulai di tengah siklus dengan uang sekarang Rp 450.000
        // Brankas Rp 50.000, sisa 10 hari ke kiriman berikutnya, lalu sudah belanja Rp 20.000 setelah disetel
        val midCycleBudget = sampleBudget(
            total = 2_000_000.0,
            current = 450_000.0,
            brankas = 50_000.0
        )
        val summary = BudgetCalculator.calculate(
            budget = midCycleBudget,
            totalExpensesMonth = 20_000.0,
            todayExpenses = 20_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 20_000.0
        )
        assertEquals(380_000.0, summary.sisaUang, 0.01)
        assertEquals(38_000.0, summary.jatahHarian, 0.01)
        assertEquals(FinancialStatus.SULTAN, summary.status)
    }

    @Test
    fun rollover_resetsMidCycleBalanceToFullPeriodicBudgetOnPayday() {
        val dayMillis = 24L * 60 * 60 * 1000
        val now = 1_764_500_000_000L
        val pastPayday = DateUtils.getStartOfDayFor(now) - dayMillis

        val budget = sampleBudget(
            total = 500_000.0,
            current = 120_000.0,
            brankas = 50_000.0,
            cycleType = CycleType.MINGGUAN,
            intervalDays = 7,
            nextPayday = pastPayday
        )

        val rolled = DateUtils.rolloverBudgetIfNeeded(budget, nowMillis = now)
        assertNotNull(rolled)
        assertEquals(500_000.0, rolled!!.currentBalance, 0.01)
        assertEquals(6, DateUtils.getDaysUntil(rolled.nextPayday, fromMillis = now))
        assertNull(DateUtils.rolloverBudgetIfNeeded(rolled, nowMillis = now))
    }

    @Test
    fun menuFilter_respectsTanggalTuaAndBudget() {
        val cheapMenus = MenuDataProvider.filterMenus("tanggal_tua", 6000.0, affordableOnly = true)
        assertTrue(cheapMenus.isNotEmpty())
        assertTrue(cheapMenus.all { it.isTanggalTua && it.price <= 6000.0 })
    }

    @Test
    fun transferBrankasOut_doesNotLeakMoneyIntoDailyBalance() {
        val original = sampleBudget(total = 1_500_000.0, current = 1_500_000.0, brankas = 300_000.0)
        val before = BudgetCalculator.calculate(
            budget = original,
            totalExpensesMonth = 200_000.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 5,
            expensesSinceBalanceSet = 200_000.0
        )

        val transferred = BudgetCalculator.applyBrankasTransferOut(original)
        val after = BudgetCalculator.calculate(
            budget = transferred,
            totalExpensesMonth = 200_000.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 5,
            expensesSinceBalanceSet = 200_000.0
        )

        assertEquals(0.0, transferred.brankasAmount, 0.01)
        assertEquals(1_200_000.0, transferred.currentBalance, 0.01)
        assertEquals(before.sisaUang, after.sisaUang, 0.01)
        assertEquals(before.jatahHarian, after.jatahHarian, 0.01)
    }

    @Test
    fun calculate_includesAdditionalIncomeAccurately() {
        val budget = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 200_000.0)
        val summary = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 100_000.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 2,
            expensesSinceBalanceSet = 100_000.0,
            incomesSinceBalanceSet = 300_000.0
        )
        // usable = 800k + 300k income - 100k expense = 1.000.000
        assertEquals(1_000_000.0, summary.sisaUang, 0.01)
        assertEquals(100_000.0, summary.jatahHarian, 0.01)
        assertEquals(FinancialStatus.SULTAN, summary.status)
    }

    @Test
    fun menuFilter_includesCustomMenusAndSearchQuery() {
        val custom = listOf(
            MenuItem("Warung Bu Sari Telur", 9000.0, "makan_siang", "", true, "", customId = 99L)
        )
        val matched = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 10000.0,
            affordableOnly = true,
            customMenus = custom,
            searchQuery = "Bu Sari"
        )
        assertEquals(1, matched.size)
        assertEquals(99L, matched.first().customId)
    }

    @Test
    fun calculate_brankasExceedingInitialBalanceCoveredByIncomeDoesNotLeak() {
        val budget = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 1_200_000.0)
        val summary = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 2,
            expensesSinceBalanceSet = 0.0,
            incomesSinceBalanceSet = 500_000.0
        )
        // Total live = 1.000.000 + 500.000 = 1.500.000; Brankas = 1.200.000 -> Sisa = 300.000
        assertEquals(300_000.0, summary.sisaUang, 0.01)
        assertEquals(30_000.0, summary.jatahHarian, 0.01)
    }

    @Test
    fun transferBrankasOut_withAdditionalIncomeDoesNotLeakDailyBalance() {
        val original = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 1_200_000.0)
        val before = BudgetCalculator.calculate(
            budget = original,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 2,
            expensesSinceBalanceSet = 0.0,
            incomesSinceBalanceSet = 500_000.0
        )

        val transferred = BudgetCalculator.applyBrankasTransferOut(original)
        val after = BudgetCalculator.calculate(
            budget = transferred,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 2,
            expensesSinceBalanceSet = 0.0,
            incomesSinceBalanceSet = 500_000.0
        )

        assertEquals(0.0, transferred.brankasAmount, 0.01)
        assertEquals(before.sisaUang, after.sisaUang, 0.01)
        assertEquals(300_000.0, after.sisaUang, 0.01)
    }
}
