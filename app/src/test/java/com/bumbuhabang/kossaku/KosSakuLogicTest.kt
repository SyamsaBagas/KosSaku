package com.bumbuhabang.kossaku

import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.data.model.MenuContentType
import com.bumbuhabang.kossaku.data.model.MenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.ui.target.PocketGroup
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.MenuDataProvider
import com.bumbuhabang.kossaku.util.PasswordHasher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
        // Total siap pakai 1.800.000 untuk 30 hari => jatah hari ini 60.000 langsung diambil,
        // sisa uang untuk 29 hari berikutnya = 1.740.000, jatah harian = 60.000
        assertEquals(60_000.0, summary.remainingToday, 0.01)
        assertEquals(1_740_000.0, summary.sisaUang, 0.01)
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
        // Awal hari 200.000 untuk 15 hari => jatah hari ini 13.333, belanja hari ini 50.000 (melebihi jatah)
        // => sisa jatah hari ini 0, sisa uang 150.000 untuk 14 hari berikutnya => jatah harian 10.714,29
        assertEquals(0.0, summary.remainingToday, 0.01)
        assertEquals(150_000.0, summary.sisaUang, 0.01)
        assertEquals(150_000.0 / 14.0, summary.jatahHarian, 0.01)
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
        // Uang siap pakai awal hari 400.000 => jatah hari ini 40.000 langsung diambil,
        // sisa uang 360.000 TIDAK berkurang meski belanja 20.000 hari ini.
        assertEquals(360_000.0, summary.sisaUang, 0.01)
        assertEquals(40_000.0, summary.jatahHarian, 0.01)
        assertEquals(20_000.0, summary.remainingToday, 0.01)
        assertEquals(FinancialStatus.WASPADA, summary.status)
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
        // jatah hari ini 100k diambil langsung => sisa uang 900.000 untuk 9 hari => jatah harian 100.000
        assertEquals(100_000.0, summary.remainingToday, 0.01)
        assertEquals(900_000.0, summary.sisaUang, 0.01)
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
        // Total live = 1.500.000; Brankas = 1.200.000 -> Siap pakai = 300.000
        // Jatah hari ini 30.000 diambil langsung -> Sisa uang = 270.000 (9 hari), jatah harian = 30.000
        assertEquals(30_000.0, summary.remainingToday, 0.01)
        assertEquals(270_000.0, summary.sisaUang, 0.01)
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
        assertEquals(270_000.0, after.sisaUang, 0.01)
    }

    // === Sisa jatah harian ===

    @Test
    fun dayLeftover_isAllowanceMinusSpent() {
        // 1.000.000 untuk 10 hari => jatah 100.000, belanja 60.000 => sisa 40.000
        val leftover = BudgetCalculator.dayLeftover(1_000_000.0, 10, 0.0, 60_000.0)
        assertEquals(40_000.0, leftover, 0.01)
        assertEquals(0.0, BudgetCalculator.dayLeftover(1_000_000.0, 10, 0.0, 150_000.0), 0.01)
    }

    @Test
    fun carryToNextDay_addsWholeLeftoverToTodayOnly() {
        // Awal hari ini sisa 940.000 untuk 9 hari, 40.000 di antaranya sisa kemarin.
        val budget = sampleBudget(total = 940_000.0, brankas = 0.0)
        val today = DateUtils.getStartOfDay()
        val carried = BudgetCalculator.applyLeftoverCarryToNextDay(budget, 40_000.0, today)
        val summary = BudgetCalculator.calculate(
            budget = carried,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 9,
            elapsedDays = 2,
            todayCarryOver = carried.carryOverAmount
        )
        // Hari ini: 900.000/9 + 40.000 = 140.000 ; hari lain tetap 100.000
        assertEquals(140_000.0, summary.remainingToday, 0.01)
        assertEquals(100_000.0, summary.jatahHarian, 0.01)
        assertEquals(today, carried.leftoverCheckedDay)
    }

    @Test
    fun spreadEvenly_keepsDefaultEvenDistribution() {
        val budget = sampleBudget(total = 940_000.0, brankas = 0.0)
        val spread = BudgetCalculator.applyLeftoverSpread(budget, DateUtils.getStartOfDay())
        val summary = BudgetCalculator.calculate(
            budget = spread,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 9,
            elapsedDays = 2
        )
        assertEquals(940_000.0 / 9, summary.remainingToday, 0.01)
        assertEquals(940_000.0 / 9, summary.jatahHarian, 0.01)
    }

    @Test
    fun leftoverToBrankasOrTarget_removesItFromDailyMoney() {
        val budget = sampleBudget(total = 940_000.0, brankas = 0.0)
        val today = DateUtils.getStartOfDay()
        val toBrankas = BudgetCalculator.applyLeftoverToBrankas(budget, 40_000.0, today)
        val toTarget = BudgetCalculator.applyLeftoverToTarget(budget, 40_000.0, today)
        assertEquals(40_000.0, toBrankas.brankasAmount, 0.01)
        assertEquals(900_000.0, toTarget.currentBalance, 0.01)
        listOf(toBrankas, toTarget).forEach { b ->
            val summary = BudgetCalculator.calculate(
                budget = b,
                totalExpensesMonth = 0.0,
                todayExpenses = 0.0,
                daysUntilPayday = 9,
                elapsedDays = 2
            )
            assertEquals(100_000.0, summary.jatahHarian, 0.01)
        }
    }

    @Test
    fun status_followsRemainingTodayAndRecoversFromOrangeToGreen() {
        val budget = sampleBudget(total = 1_500_000.0, current = 1_500_000.0, brankas = 0.0)

        // Awal hari: sisa jatah hari ini Rp 50.000 -> Hijau (SULTAN / AMAN)
        val initial = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 30,
            elapsedDays = 1
        )
        assertEquals(50_000.0, initial.remainingToday, 0.01)
        assertEquals(FinancialStatus.SULTAN, initial.status)

        // Belanja Rp 25.000 hari ini: sisa jatah hari ini Rp 25.000 -> Oranye (WASPADA)
        val afterSpend = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 25_000.0,
            todayExpenses = 25_000.0,
            daysUntilPayday = 30,
            elapsedDays = 1,
            expensesSinceBalanceSet = 25_000.0
        )
        assertEquals(25_000.0, afterSpend.remainingToday, 0.01)
        assertEquals(FinancialStatus.WASPADA, afterSpend.status)

        // Walaupun pengeluaran siklus ini tinggi (misal Rp 200.000 di hari ke-1),
        // begitu saldo ditambah / pemasukan masuk sehingga sisa jatah hari ini >= Rp 35.000,
        // status wajib kembali Hijau (SULTAN / AMAN), tidak nyangkut di Oranye (WASPADA).
        val recoveredViaIncome = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 200_000.0,
            todayExpenses = 25_000.0,
            daysUntilPayday = 30,
            elapsedDays = 1,
            expensesSinceBalanceSet = 200_000.0,
            incomesSinceBalanceSet = 600_000.0
        )
        assertTrue(recoveredViaIncome.remainingToday >= BudgetCalculator.WASPADA_THRESHOLD)
        assertEquals(FinancialStatus.SULTAN, recoveredViaIncome.status)

        // Begitu pula ketika carry-over sisa kemarin membuat sisa jatah hari ini >= Rp 35.000
        // meski jatah harian dasar di bawah Rp 35.000.
        val lowBaseBudget = sampleBudget(total = 750_000.0, current = 750_000.0, brankas = 0.0)
        val today = DateUtils.getStartOfDay()
        val withCarry = BudgetCalculator.applyLeftoverCarryToNextDay(lowBaseBudget, 15_000.0, today)
        val recoveredViaCarry = BudgetCalculator.calculate(
            budget = withCarry,
            totalExpensesMonth = 100_000.0,
            todayExpenses = 0.0,
            daysUntilPayday = 30,
            elapsedDays = 1,
            expensesSinceBalanceSet = 0.0,
            todayCarryOver = withCarry.carryOverAmount
        )
        // Base (750k - 15k)/30 + 15k = 24.500 + 15.000 = 39.500 (>= 35.000 -> Hijau)
        assertEquals(39_500.0, recoveredViaCarry.remainingToday, 0.01)
        assertEquals(FinancialStatus.SULTAN, recoveredViaCarry.status)
    }

    @Test
    fun spendingWithinDailyAllowance_doesNotReduceSisaUangOrFutureDailyAllowance() {
        val budget = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 0.0)

        val startOfDay = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 0.0,
            todayExpenses = 0.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 0.0
        )
        assertEquals(100_000.0, startOfDay.remainingToday, 0.01)
        assertEquals(900_000.0, startOfDay.sisaUang, 0.01)
        assertEquals(100_000.0, startOfDay.jatahHarian, 0.01)

        // Belanja Rp 35.000 hari ini -> hanya sisa jatah hari ini yang berkurang, sisa uang TETAP Rp 900.000
        val afterLunch = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 35_000.0,
            todayExpenses = 35_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 35_000.0
        )
        assertEquals(65_000.0, afterLunch.remainingToday, 0.01)
        assertEquals(900_000.0, afterLunch.sisaUang, 0.01)
        assertEquals(100_000.0, afterLunch.jatahHarian, 0.01)

        // Habiskan tepat jatah hari ini Rp 100.000 -> sisa uang masih tetap Rp 900.000
        val spentExactAllowance = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 100_000.0,
            todayExpenses = 100_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 100_000.0
        )
        assertEquals(0.0, spentExactAllowance.remainingToday, 0.01)
        assertEquals(900_000.0, spentExactAllowance.sisaUang, 0.01)
        assertEquals(100_000.0, spentExactAllowance.jatahHarian, 0.01)
    }

    @Test
    fun spendingBeyondDailyAllowance_deductsOnlyExcessFromSisaUang() {
        val budget = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 0.0)

        // Jatah hari ini 100.000, tapi belanja 130.000 -> kelebihan 30.000 baru memotong sisa uang (900k -> 870k)
        val overspent = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 130_000.0,
            todayExpenses = 130_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 130_000.0
        )
        assertEquals(0.0, overspent.remainingToday, 0.01)
        assertEquals(870_000.0, overspent.sisaUang, 0.01)
        assertEquals(870_000.0 / 9.0, overspent.jatahHarian, 0.01)
    }

    @Test
    fun lastDayBeforePayday_allocatesAllToTodayAndKeepsStatusAccurate() {
        val budget = sampleBudget(total = 100_000.0, current = 100_000.0, brankas = 0.0)

        val lastDay = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 20_000.0,
            todayExpenses = 20_000.0,
            daysUntilPayday = 1,
            elapsedDays = 30,
            expensesSinceBalanceSet = 20_000.0
        )
        assertEquals(80_000.0, lastDay.remainingToday, 0.01)
        assertEquals(0.0, lastDay.sisaUang, 0.01)
        assertEquals(100_000.0, lastDay.jatahHarian, 0.01)
        assertEquals(FinancialStatus.SULTAN, lastDay.status)
    }

    @Test
    fun midMonthIncome_boostsAllowanceAndSisaUangWithoutResettingBudget() {
        val budget = sampleBudget(total = 1_000_000.0, current = 1_000_000.0, brankas = 0.0)

        // Belanja 30.000 lalu dapat pemasukan tambahan 200.000 tanpa ubah totalBudget
        val withIncome = BudgetCalculator.calculate(
            budget = budget,
            totalExpensesMonth = 30_000.0,
            todayExpenses = 30_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 30_000.0,
            incomesSinceBalanceSet = 200_000.0
        )
        // Total awal hari efektif = 1.200.000 / 10 = 120.000/hr
        // Sisa jatah hari ini = 120.000 - 30.000 = 90.000 ; Sisa uang saku = 1.080.000 ; Jatah harian = 120.000
        assertEquals(90_000.0, withIncome.remainingToday, 0.01)
        assertEquals(1_080_000.0, withIncome.sisaUang, 0.01)
        assertEquals(120_000.0, withIncome.jatahHarian, 0.01)
        assertEquals(FinancialStatus.SULTAN, withIncome.status)
    }

    @Test
    fun menuFilter_handlesZeroRemainingTodayWhenBudgetConfiguredVsUnconfigured() {
        // Saat saku SUDAH diatur tapi sisa jatah hari ini habis (Rp 0) dan switch "Sesuai jatah" aktif -> kosong
        val exhaustedToday = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = true,
            hasBudgetConfigured = true
        )
        assertTrue(exhaustedToday.isEmpty())

        // Saat saku BELUM diatur (hasBudgetConfigured = false) -> tetap tampilkan semua rekomendasi menu
        val unconfiguredBudget = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = true,
            hasBudgetConfigured = false
        )
        assertTrue(unconfiguredBudget.isNotEmpty())
    }

    @Test
    fun getStartOfWeek_returnsMondayMidnightAccurately() {
        val sundayCal = java.util.Calendar.getInstance().apply {
            set(2026, java.util.Calendar.DECEMBER, 27, 15, 30, 0) // Minggu, 27 Des 2026
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val mondayStart = DateUtils.getStartOfWeek(sundayCal.timeInMillis)
        val resultCal = java.util.Calendar.getInstance().apply { timeInMillis = mondayStart }
        assertEquals(java.util.Calendar.MONDAY, resultCal.get(java.util.Calendar.DAY_OF_WEEK))
        assertEquals(21, resultCal.get(java.util.Calendar.DAY_OF_MONTH))
        assertEquals(0, resultCal.get(java.util.Calendar.HOUR_OF_DAY))
    }

    @Test
    fun passwordHasher_saltsAndVerifiesAccurately() {
        val hash1 = PasswordHasher.hashPassword("kossaku123")
        val hash2 = PasswordHasher.hashPassword("kossaku123")
        assertNotEquals(hash1, hash2) // Salt acak menghasilkan hash berbeda
        assertTrue(PasswordHasher.verifyPassword("kossaku123", hash1))
        assertTrue(PasswordHasher.verifyPassword("kossaku123", hash2))
        assertFalse(PasswordHasher.verifyPassword("salah123", hash1))
        assertFalse(PasswordHasher.verifyPassword("kossaku123", ""))
    }

    @Test
    fun applyBrankasToSpendable_forTodayAndSpreadEvenlyWhenMoneyRunsOut() {
        val today = DateUtils.getStartOfDay()
        // Total uang fisik 150.000: Brankas 100.000, uang saku 50.000.
        // Hari ini sudah belanja habis seluruh 50.000 -> remainingToday = 0, sisaUang = 0.
        val exhaustedBudget = sampleBudget(total = 150_000.0, current = 150_000.0, brankas = 100_000.0)

        val before = BudgetCalculator.calculate(
            budget = exhaustedBudget,
            totalExpensesMonth = 50_000.0,
            todayExpenses = 50_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 50_000.0
        )
        assertEquals(0.0, before.remainingToday, 0.01)
        assertEquals(0.0, before.sisaUang, 0.01)

        // Opsi 1: Cairkan Rp 40.000 dari Brankas khusus untuk Jatah Hari Ini
        val forTodayBudget = BudgetCalculator.applyBrankasToSpendable(
            budget = exhaustedBudget,
            withdrawAmount = 40_000.0,
            mode = BudgetCalculator.BrankasDisbursementMode.FOR_TODAY,
            todayStart = today,
            daysUntilPayday = 10,
            todayExpenses = 50_000.0,
            expensesSinceBalanceSet = 50_000.0,
            incomesSinceBalanceSet = 0.0
        )
        assertEquals(60_000.0, forTodayBudget.brankasAmount, 0.01)
        val afterForToday = BudgetCalculator.calculate(
            budget = forTodayBudget,
            totalExpensesMonth = 50_000.0,
            todayExpenses = 50_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 50_000.0,
            todayCarryOver = forTodayBudget.carryOverAmount
        )
        assertEquals(40_000.0, afterForToday.remainingToday, 0.01)
        assertEquals(0.0, afterForToday.sisaUang, 0.01)

        // Opsi 2: Cairkan Rp 100.000 dari Brankas dibagi rata ke 10 hari tersisa (+10.000/hari)
        val spreadBudget = BudgetCalculator.applyBrankasToSpendable(
            budget = exhaustedBudget,
            withdrawAmount = 100_000.0,
            mode = BudgetCalculator.BrankasDisbursementMode.SPREAD_EVENLY,
            todayStart = today,
            daysUntilPayday = 10,
            todayExpenses = 50_000.0,
            expensesSinceBalanceSet = 50_000.0,
            incomesSinceBalanceSet = 0.0
        )
        assertEquals(0.0, spreadBudget.brankasAmount, 0.01)
        val afterSpread = BudgetCalculator.calculate(
            budget = spreadBudget,
            totalExpensesMonth = 50_000.0,
            todayExpenses = 50_000.0,
            daysUntilPayday = 10,
            elapsedDays = 1,
            expensesSinceBalanceSet = 50_000.0,
            todayCarryOver = spreadBudget.carryOverAmount
        )
        assertEquals(10_000.0, afterSpread.remainingToday, 0.01)
        assertEquals(90_000.0, afterSpread.sisaUang, 0.01)
        assertEquals(10_000.0, afterSpread.jatahHarian, 0.01)
    }

    @Test
    fun shortfallCoverFromBrankas_coversExactDeficitWithoutLeaking() {
        val today = DateUtils.getStartOfDay()
        // Sisa uang saku tinggal Rp 5.000 (total 205.000 - brankas 200.000), mau makan Rp 20.000 (kurang Rp 15.000)
        val budget = sampleBudget(total = 205_000.0, current = 205_000.0, brankas = 200_000.0)
        val coveredBudget = BudgetCalculator.applyBrankasToSpendable(
            budget = budget,
            withdrawAmount = 15_000.0,
            mode = BudgetCalculator.BrankasDisbursementMode.FOR_TODAY,
            todayStart = today,
            daysUntilPayday = 5,
            todayExpenses = 0.0,
            expensesSinceBalanceSet = 0.0,
            incomesSinceBalanceSet = 0.0
        )
        assertEquals(185_000.0, coveredBudget.brankasAmount, 0.01)

        // Setelah transaksi Rp 20.000 dicatat: sisa uang & jatah hari ini tepat Rp 0, brankas sisa Rp 185.000
        val afterExpense = BudgetCalculator.calculate(
            budget = coveredBudget,
            totalExpensesMonth = 20_000.0,
            todayExpenses = 20_000.0,
            daysUntilPayday = 5,
            elapsedDays = 1,
            expensesSinceBalanceSet = 20_000.0,
            todayCarryOver = coveredBudget.carryOverAmount
        )
        assertEquals(0.0, afterExpense.remainingToday, 0.01)
        assertEquals(0.0, afterExpense.sisaUang, 0.01)
    }

    @Test
    fun menuFilter_supportsTabsPriceRangeContentTypeAndRelatedMenus() {
        val customRecipe = CustomMenuItem(
            id = 42L,
            name = "Omelet Mie Kos",
            price = 6000.0,
            category = "makan_malam",
            isTanggalTua = true,
            contentType = MenuContentType.RESEP,
            ingredients = "1 bungkus mie\n1 butir telur",
            recipeSteps = "Rebus mie\nCampur telur lalu goreng"
        ).toMenuItem()

        assertTrue(customRecipe.hasRecipe)

        // Tab Termurah -> sorted by price ascending
        val cheapest = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = false,
            customMenus = listOf(customRecipe),
            hasBudgetConfigured = false,
            tabMode = MenuDataProvider.TAB_TERMURAH
        )
        assertTrue(cheapest.zipWithNext().all { (a, b) -> a.price <= b.price })

        // Tab Tanggal Tua -> all items must be isTanggalTua
        val tanggalTua = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = false,
            customMenus = listOf(customRecipe),
            hasBudgetConfigured = false,
            tabMode = MenuDataProvider.TAB_TANGGAL_TUA
        )
        assertTrue(tanggalTua.isNotEmpty())
        assertTrue(tanggalTua.all { it.isTanggalTua })

        // Filter by price range <= 5rb
        val under5k = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = false,
            hasBudgetConfigured = false,
            priceFilter = MenuDataProvider.PRICE_UNDER_5K
        )
        assertTrue(under5k.isNotEmpty())
        assertTrue(under5k.all { it.price <= 5000.0 })

        // Tab Menu Saya -> custom menus only
        val onlyCustom = MenuDataProvider.filterMenus(
            category = "semua",
            maxBudget = 0.0,
            affordableOnly = false,
            customMenus = listOf(customRecipe),
            hasBudgetConfigured = false,
            tabMode = MenuDataProvider.TAB_MENU_SAYA
        )
        assertEquals(1, onlyCustom.size)
        assertEquals(42L, onlyCustom.first().customId)

        // Related menu recommendations exclude current item and respect limit
        val sample = MenuDataProvider.getAllMenus().first()
        val related = MenuDataProvider.getRelatedMenus(sample, listOf(customRecipe), limit = 4)
        assertEquals(4, related.size)
        assertTrue(related.none { it.name == sample.name && it.customId == sample.customId })
    }

    @Test
    fun pocketGroup_infersVisualStyleAndCategoryFromManualPurpose() {
        assertEquals(PocketGroup.JAJAN, PocketGroup.inferVisualStyle("Jajan kopi harian"))
        assertEquals(PocketGroup.NABUNG, PocketGroup.inferVisualStyle("Nabung beli laptop"))
        assertEquals(PocketGroup.KEBUTUHAN, PocketGroup.inferVisualStyle("Bayar listrik & kos"))
        assertEquals(PocketGroup.DARURAT, PocketGroup.inferVisualStyle("Dana jaga-jaga darurat"))
        assertEquals(PocketGroup.HIBURAN, PocketGroup.inferVisualStyle("Liburan akhir semester"))
        assertEquals(PocketGroup.LAINNYA, PocketGroup.inferVisualStyle("Kado ulang tahun"))
        assertEquals("jajan", PocketGroup.toTransactionCategory("Jajan sore"))
        assertEquals("makan", PocketGroup.toTransactionCategory("Kebutuhan kos"))
    }
}
