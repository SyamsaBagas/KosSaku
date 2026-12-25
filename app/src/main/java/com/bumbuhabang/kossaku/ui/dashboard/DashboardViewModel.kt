package com.bumbuhabang.kossaku.ui.dashboard

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import com.bumbuhabang.kossaku.KosSakuApp
import com.bumbuhabang.kossaku.data.local.CategoryTotal
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.FinancialStatus
import com.bumbuhabang.kossaku.data.model.LeftoverChoice
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.repository.KosSakuRepository
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.FinancialSummary
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.NotificationHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Tawaran untuk sisa jatah harian kemarin yang menunggu keputusan pengguna. */
data class LeftoverOffer(
    val amount: Double,
    /** Awal hari (hari ini) tempat keputusan berlaku. */
    val todayStart: Long,
    /** Jumlah hari tersisa sampai kiriman berikutnya (termasuk hari ini). */
    val daysRemaining: Int
) {
    val perDayIfSpread: Double get() = amount / daysRemaining.coerceAtLeast(1)
}

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: KosSakuRepository =
        (application as KosSakuApp).repository

    val latestBudget: LiveData<MonthlyBudget?> = repository.getLatestBudget()
    val allTransactions: LiveData<List<Transaction>> = repository.allTransactions
    val recentExpenses: LiveData<List<Transaction>> = repository.recentExpenses
    val allCustomMenus: LiveData<List<CustomMenuItem>> = repository.allCustomMenus
    val activeTargets: LiveData<List<SavingsTarget>> = repository.activeTargets

    private val _pendingLeftover = MutableLiveData<LeftoverOffer?>(null)
    val pendingLeftover: LiveData<LeftoverOffer?> = _pendingLeftover

    /** Hari di mana tawaran sisa sudah dijawab / ditunda pada sesi ini (mencegah dialog muncul ulang). */
    private var leftoverSuppressedDay: Long = 0L

    private val _sisaUang = MutableLiveData(0.0)
    val sisaUang: LiveData<Double> = _sisaUang

    private val _liveTotalMoney = MutableLiveData<Double?>(null)
    val liveTotalMoney: LiveData<Double?> = _liveTotalMoney

    private val _jatahHarian = MutableLiveData(0.0)
    val jatahHarian: LiveData<Double> = _jatahHarian

    private val _sisaHariKiriman = MutableLiveData(0)
    val sisaHariKiriman: LiveData<Int> = _sisaHariKiriman

    private val _estimasiBertahan = MutableLiveData(0)
    val estimasiBertahan: LiveData<Int> = _estimasiBertahan

    private val _spentToday = MutableLiveData(0.0)
    val spentToday: LiveData<Double> = _spentToday

    private val _remainingToday = MutableLiveData(0.0)
    val remainingToday: LiveData<Double> = _remainingToday

    private val _spentMonth = MutableLiveData(0.0)
    val spentMonth: LiveData<Double> = _spentMonth

    private val _incomeCycle = MutableLiveData(0.0)
    val incomeCycle: LiveData<Double> = _incomeCycle

    private val _categoryBreakdown = MutableLiveData<List<CategoryTotal>>(emptyList())
    val categoryBreakdown: LiveData<List<CategoryTotal>> = _categoryBreakdown

    private val _status = MutableLiveData(FinancialStatus.SULTAN)
    val status: LiveData<FinancialStatus> = _status

    private data class CalculationContext(
        val budget: MonthlyBudget,
        val totalExpensesCycle: Double,
        val todayExpenses: Double,
        val daysUntilPayday: Int,
        val elapsedDays: Int,
        val expensesSinceBalanceSet: Double,
        val incomesSinceBalanceSet: Double,
        val todayCarryOver: Double
    )

    private var latestCalcContext: CalculationContext? = null
    private var calcJob: Job? = null

    fun previewWithAdditionalIncome(extraIncome: Double): FinancialSummary? {
        val ctx = latestCalcContext ?: return null
        val safeExtra = extraIncome.coerceAtLeast(0.0)
        return BudgetCalculator.calculate(
            budget = ctx.budget,
            totalExpensesMonth = ctx.totalExpensesCycle,
            todayExpenses = ctx.todayExpenses,
            daysUntilPayday = ctx.daysUntilPayday,
            elapsedDays = ctx.elapsedDays,
            expensesSinceBalanceSet = ctx.expensesSinceBalanceSet,
            incomesSinceBalanceSet = ctx.incomesSinceBalanceSet + safeExtra,
            todayCarryOver = ctx.todayCarryOver
        )
    }

    fun calculateFinancials(budget: MonthlyBudget) {
        calcJob?.cancel()
        calcJob = viewModelScope.launch {
            val rolledBudget = DateUtils.rolloverBudgetIfNeeded(budget)
            if (rolledBudget != null) {
                repository.updateBudget(rolledBudget)
                return@launch
            }

            val startOfDay = DateUtils.getStartOfDay()
            val endOfDay = DateUtils.getEndOfDay()

            val cycleStart = budget.cycleStartAt.takeIf { it > 0L } ?: DateUtils.getStartOfMonth()
            val balanceAnchor = budget.balanceSetAt.takeIf { it > 0L } ?: cycleStart

            val totalExpensesCycle = repository.getTotalExpensesSince(cycleStart)
            val totalIncomeCycle = repository.getTotalIncomeSince(cycleStart)
            val expensesSinceBalanceSet = repository.getTotalExpensesSince(balanceAnchor)
            val incomesSinceBalanceSet = repository.getTotalIncomeSince(balanceAnchor)
            // Pengeluaran sebelum "uang sekarang" diatur sudah tercermin di saldo, jangan dihitung dua kali.
            val todayWindowStart = maxOf(startOfDay, balanceAnchor)
            val todayExpenses = repository.getTotalExpensesBetweenSync(todayWindowStart, endOfDay)
            val breakdown = repository.getExpensesByCategorySinceSync(cycleStart)

            val daysUntilPayday = DateUtils.getDaysUntil(budget.nextPayday).coerceAtLeast(1)
            val elapsedDays = DateUtils.getDaysSince(cycleStart).coerceAtLeast(1)

            if (budget.leftoverCheckedDay < startOfDay) {
                val offer = detectYesterdayLeftover(
                    budget = budget,
                    todayStart = startOfDay,
                    cycleStart = cycleStart,
                    balanceAnchor = balanceAnchor,
                    expensesSinceBalanceSet = expensesSinceBalanceSet,
                    incomesSinceBalanceSet = incomesSinceBalanceSet,
                    daysUntilPayday = daysUntilPayday
                )
                if (offer == null) {
                    // Tidak ada sisa berarti / tidak relevan: tandai selesai, kalkulasi ulang dipicu otomatis.
                    repository.updateBudget(budget.copy(leftoverCheckedDay = startOfDay))
                    return@launch
                }
                if (leftoverSuppressedDay != startOfDay) {
                    _pendingLeftover.postValue(offer)
                }
            } else if (_pendingLeftover.value != null) {
                _pendingLeftover.postValue(null)
            }

            val todayCarryOver =
                if (budget.carryOverDate == startOfDay) budget.carryOverAmount else 0.0

            latestCalcContext = CalculationContext(
                budget = budget,
                totalExpensesCycle = totalExpensesCycle,
                todayExpenses = todayExpenses,
                daysUntilPayday = daysUntilPayday,
                elapsedDays = elapsedDays,
                expensesSinceBalanceSet = expensesSinceBalanceSet,
                incomesSinceBalanceSet = incomesSinceBalanceSet,
                todayCarryOver = todayCarryOver
            )

            val summary = BudgetCalculator.calculate(
                budget = budget,
                totalExpensesMonth = totalExpensesCycle,
                todayExpenses = todayExpenses,
                daysUntilPayday = daysUntilPayday,
                elapsedDays = elapsedDays,
                expensesSinceBalanceSet = expensesSinceBalanceSet,
                incomesSinceBalanceSet = incomesSinceBalanceSet,
                todayCarryOver = todayCarryOver
            )

            val liveTotal = (budget.currentBalance + incomesSinceBalanceSet - expensesSinceBalanceSet)
                .coerceAtLeast(0.0)

            _liveTotalMoney.postValue(liveTotal)
            _sisaUang.postValue(summary.sisaUang)
            _jatahHarian.postValue(summary.jatahHarian)
            _sisaHariKiriman.postValue(summary.sisaHariKiriman)
            _estimasiBertahan.postValue(summary.estimasiBertahan)
            _spentToday.postValue(summary.spentToday)
            _remainingToday.postValue(summary.remainingToday)
            _spentMonth.postValue(summary.spentMonth)
            _incomeCycle.postValue(totalIncomeCycle)
            _categoryBreakdown.postValue(breakdown)
            _status.postValue(summary.status)

            NotificationHelper.notifyIfStatusCritical(
                getApplication(),
                summary.status,
                summary.remainingToday,
                summary.estimasiBertahan
            )
        }
    }

    fun addTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.insertTransaction(transaction)
            repository.getLatestBudgetSync()?.let { calculateFinancials(it) }
        }
    }

    fun updateTransaction(transaction: Transaction) {
        viewModelScope.launch {
            repository.updateTransaction(transaction)
            repository.getLatestBudgetSync()?.let { calculateFinancials(it) }
        }
    }

    fun deleteTransaction(transaction: Transaction) {
        viewModelScope.launch {
            ImageStorageHelper.deleteImageIfExists(transaction.imagePath)
            repository.deleteTransaction(transaction)
            repository.getLatestBudgetSync()?.let { calculateFinancials(it) }
        }
    }

    fun attachPhotoToTransaction(transactionId: Long, newImagePath: String) {
        viewModelScope.launch {
            val existing = repository.getTransactionByIdSync(transactionId) ?: return@launch
            if (existing.imagePath != null && existing.imagePath != newImagePath) {
                ImageStorageHelper.deleteImageIfExists(existing.imagePath)
            }
            repository.updateTransaction(existing.copy(imagePath = newImagePath))
        }
    }

    fun addCustomMenu(item: CustomMenuItem) {
        viewModelScope.launch {
            repository.insertCustomMenu(item)
        }
    }

    fun deleteCustomMenu(id: Long) {
        viewModelScope.launch {
            repository.deleteCustomMenuById(id)
        }
    }

    suspend fun getCycleTransactionsSync(budget: MonthlyBudget?): List<Transaction> {
        val cycleStart = budget?.cycleStartAt?.takeIf { it > 0L } ?: DateUtils.getStartOfMonth()
        return repository.getTransactionsSinceSync(cycleStart)
    }

    fun saveBudget(
        totalBudget: Double,
        currentBalance: Double,
        brankasAmount: Double,
        fixedCostAmount: Double,
        cycleType: String,
        paydayDay: Int,
        cycleIntervalDays: Int,
        nextPayday: Long
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val month = DateUtils.getCurrentMonth()
            val year = DateUtils.getCurrentYear()

            val existing = repository.getLatestBudgetSync()
            if (existing != null) {
                val cycleStart = if (existing.cycleType == cycleType && existing.cycleStartAt > 0L) {
                    existing.cycleStartAt
                } else {
                    DateUtils.getStartOfDay()
                }
                repository.updateBudget(
                    existing.copy(
                        totalBudget = totalBudget,
                        currentBalance = currentBalance,
                        balanceSetAt = now,
                        cycleType = cycleType,
                        cycleIntervalDays = cycleIntervalDays,
                        cycleStartAt = cycleStart,
                        brankasAmount = brankasAmount,
                        fixedCostAmount = fixedCostAmount,
                        paydayDay = paydayDay,
                        month = month,
                        year = year,
                        nextPayday = nextPayday
                    )
                )
            } else {
                repository.insertBudget(
                    MonthlyBudget(
                        totalBudget = totalBudget,
                        currentBalance = currentBalance,
                        balanceSetAt = now,
                        cycleType = cycleType,
                        cycleIntervalDays = cycleIntervalDays,
                        cycleStartAt = DateUtils.getStartOfDay(),
                        brankasAmount = brankasAmount,
                        fixedCostAmount = fixedCostAmount,
                        isBrankasLocked = true,
                        paydayDay = paydayDay,
                        month = month,
                        year = year,
                        nextPayday = nextPayday,
                        createdAt = now
                    )
                )
            }
        }
    }

    fun updateBrankas(
        budget: MonthlyBudget,
        newBrankasAmount: Double,
        newFixedCostAmount: Double = budget.fixedCostAmount
    ) {
        viewModelScope.launch {
            repository.updateBudget(
                budget.copy(
                    brankasAmount = newBrankasAmount.coerceAtLeast(0.0),
                    fixedCostAmount = newFixedCostAmount.coerceAtLeast(0.0)
                )
            )
        }
    }

    fun transferBrankasToTarget(budget: MonthlyBudget) {
        viewModelScope.launch {
            val updated = BudgetCalculator.applyBrankasTransferOut(budget)
            repository.updateBudget(updated)
        }
    }

    fun toggleBrankasLock(budget: MonthlyBudget) {
        viewModelScope.launch {
            repository.updateBudget(
                budget.copy(isBrankasLocked = !budget.isBrankasLocked)
            )
        }
    }

    /**
     * Menghitung sisa jatah kemarin. Mengembalikan null bila tidak ada sisa yang layak ditawarkan
     * (misal saldo baru diatur hari ini, siklus baru mulai hari ini, atau sisanya sangat kecil).
     */
    private suspend fun detectYesterdayLeftover(
        budget: MonthlyBudget,
        todayStart: Long,
        cycleStart: Long,
        balanceAnchor: Long,
        expensesSinceBalanceSet: Double,
        incomesSinceBalanceSet: Double,
        daysUntilPayday: Int
    ): LeftoverOffer? {
        if (balanceAnchor >= todayStart || cycleStart >= todayStart) return null

        val yesterdayStart = DateUtils.getStartOfPreviousDay(todayStart)
        val yesterdayWindowStart = maxOf(yesterdayStart, balanceAnchor)
        val yesterdayExpenses =
            repository.getTotalExpensesBetweenSync(yesterdayWindowStart, todayStart - 1)
        val expensesSinceToday = repository.getTotalExpensesSince(todayStart)
        val incomesSinceToday = repository.getTotalIncomeSince(todayStart)

        val protectedTotal = budget.brankasAmount + budget.fixedCostAmount
        val rawRemainingNow =
            budget.currentBalance + incomesSinceBalanceSet - expensesSinceBalanceSet - protectedTotal
        // Kembalikan kondisi ke awal hari kemarin (pemasukan kemarin ikut menambah jatah kemarin).
        val yesterdayStartRemaining =
            rawRemainingNow + expensesSinceToday - incomesSinceToday + yesterdayExpenses
        val yesterdayCarryOver =
            if (budget.carryOverDate == yesterdayStart) budget.carryOverAmount else 0.0

        val leftover = BudgetCalculator.dayLeftover(
            startRemaining = yesterdayStartRemaining,
            daysUntilPayday = daysUntilPayday + 1,
            carryOver = yesterdayCarryOver,
            dayExpenses = yesterdayExpenses
        )
        // Jangan tawarkan lebih dari uang harian yang benar-benar masih ada.
        val amount = minOf(leftover, rawRemainingNow.coerceAtLeast(0.0))
        if (amount < MIN_LEFTOVER_TO_OFFER) return null

        return LeftoverOffer(
            amount = Math.floor(amount),
            todayStart = todayStart,
            daysRemaining = daysUntilPayday
        )
    }

    /** Pengguna menunda keputusan; sisa tetap dibagi rata sampai ia memilih. */
    fun deferLeftover(offer: LeftoverOffer) {
        leftoverSuppressedDay = offer.todayStart
        _pendingLeftover.value = null
    }

    fun applyLeftoverChoice(
        offer: LeftoverOffer,
        choice: LeftoverChoice,
        target: SavingsTarget? = null
    ) {
        leftoverSuppressedDay = offer.todayStart
        _pendingLeftover.value = null
        viewModelScope.launch {
            val budget = repository.getLatestBudgetSync() ?: return@launch
            if (budget.leftoverCheckedDay >= offer.todayStart) return@launch
            val day = offer.todayStart
            val updated = when (choice) {
                LeftoverChoice.CARRY_TO_NEXT_DAY ->
                    BudgetCalculator.applyLeftoverCarryToNextDay(budget, offer.amount, day)
                LeftoverChoice.SPREAD_EVENLY ->
                    BudgetCalculator.applyLeftoverSpread(budget, day)
                LeftoverChoice.TO_BRANKAS ->
                    BudgetCalculator.applyLeftoverToBrankas(budget, offer.amount, day)
                LeftoverChoice.TO_TARGET -> {
                    if (target == null) return@launch
                    val newSaved = target.savedAmount + offer.amount
                    repository.updateTarget(
                        target.copy(
                            savedAmount = newSaved,
                            isCompleted = newSaved >= target.targetAmount
                        )
                    )
                    BudgetCalculator.applyLeftoverToTarget(budget, offer.amount, day)
                }
            }
            repository.updateBudget(updated)
        }
    }

    /**
     * Menghapus seluruh data anggaran, transaksi, target tabungan, dan menu custom
     * agar aplikasi kembali ke kondisi awal (Rp 0 / Belum Diatur) tanpa merusak profil & tema.
     */
    fun resetAllFinancialData(onCompleted: (() -> Unit)? = null) {
        calcJob?.cancel()
        calcJob = null
        latestCalcContext = null
        leftoverSuppressedDay = 0L
        _pendingLeftover.value = null

        viewModelScope.launch {
            val imagePaths = repository.clearAllFinancialData()
            imagePaths.forEach { path ->
                ImageStorageHelper.deleteImageIfExists(path)
            }

            _liveTotalMoney.value = null
            _sisaUang.value = 0.0
            _jatahHarian.value = 0.0
            _sisaHariKiriman.value = 0
            _estimasiBertahan.value = 0
            _spentToday.value = 0.0
            _remainingToday.value = 0.0
            _spentMonth.value = 0.0
            _incomeCycle.value = 0.0
            _categoryBreakdown.value = emptyList()
            _status.value = FinancialStatus.SULTAN

            onCompleted?.invoke()
        }
    }

    companion object {
        /** Sisa di bawah nominal ini tidak ditawarkan (otomatis dibagi rata). */
        const val MIN_LEFTOVER_TO_OFFER = 1000.0
    }
}
