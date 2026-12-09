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
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.repository.KosSakuRepository
import com.bumbuhabang.kossaku.util.BudgetCalculator
import com.bumbuhabang.kossaku.util.DateUtils
import com.bumbuhabang.kossaku.util.ImageStorageHelper
import com.bumbuhabang.kossaku.util.NotificationHelper
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class DashboardViewModel(application: Application) : AndroidViewModel(application) {

    private val repository: KosSakuRepository =
        (application as KosSakuApp).repository

    val latestBudget: LiveData<MonthlyBudget?> = repository.getLatestBudget()
    val allTransactions: LiveData<List<Transaction>> = repository.allTransactions
    val recentExpenses: LiveData<List<Transaction>> = repository.recentExpenses
    val allCustomMenus: LiveData<List<CustomMenuItem>> = repository.allCustomMenus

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

    private var calcJob: Job? = null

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

            val summary = BudgetCalculator.calculate(
                budget = budget,
                totalExpensesMonth = totalExpensesCycle,
                todayExpenses = todayExpenses,
                daysUntilPayday = daysUntilPayday,
                elapsedDays = elapsedDays,
                expensesSinceBalanceSet = expensesSinceBalanceSet,
                incomesSinceBalanceSet = incomesSinceBalanceSet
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
                summary.jatahHarian,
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
}
