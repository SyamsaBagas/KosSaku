package com.bumbuhabang.kossaku.data.repository

import androidx.lifecycle.LiveData
import com.bumbuhabang.kossaku.data.local.CategoryTotal
import com.bumbuhabang.kossaku.data.local.KosSakuDao
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction

class KosSakuRepository(private val dao: KosSakuDao) {

    // Transactions
    val allTransactions: LiveData<List<Transaction>> = dao.getAllTransactions()
    val recentExpenses: LiveData<List<Transaction>> = dao.getRecentExpenses()

    suspend fun getTransactionByIdSync(id: Long): Transaction? =
        dao.getTransactionByIdSync(id)

    suspend fun getTransactionsSinceSync(startDate: Long): List<Transaction> =
        dao.getTransactionsSinceSync(startDate)

    fun getTransactionsBetween(start: Long, end: Long): LiveData<List<Transaction>> =
        dao.getTransactionsBetween(start, end)

    fun getTotalExpensesBetween(start: Long, end: Long): LiveData<Double> =
        dao.getTotalExpensesBetween(start, end)

    suspend fun getTotalExpensesBetweenSync(start: Long, end: Long): Double =
        dao.getTotalExpensesBetweenSync(start, end)

    suspend fun getTotalExpensesSince(start: Long): Double =
        dao.getTotalExpensesSince(start)

    suspend fun getTotalIncomeSince(start: Long): Double =
        dao.getTotalIncomeSince(start)

    fun getExpensesByCategory(start: Long, end: Long): LiveData<List<CategoryTotal>> =
        dao.getExpensesByCategory(start, end)

    suspend fun getExpensesByCategorySinceSync(start: Long): List<CategoryTotal> =
        dao.getExpensesByCategorySinceSync(start)

    suspend fun insertTransaction(transaction: Transaction) =
        dao.insertTransaction(transaction)

    suspend fun updateTransaction(transaction: Transaction) =
        dao.updateTransaction(transaction)

    suspend fun deleteTransaction(transaction: Transaction) =
        dao.deleteTransaction(transaction)

    // Budget
    fun getBudget(month: Int, year: Int): LiveData<MonthlyBudget?> =
        dao.getBudget(month, year)

    suspend fun getBudgetSync(month: Int, year: Int): MonthlyBudget? =
        dao.getBudgetSync(month, year)

    fun getLatestBudget(): LiveData<MonthlyBudget?> = dao.getLatestBudget()

    suspend fun getLatestBudgetSync(): MonthlyBudget? = dao.getLatestBudgetSync()

    suspend fun insertBudget(budget: MonthlyBudget) = dao.insertBudget(budget)
    suspend fun updateBudget(budget: MonthlyBudget) = dao.updateBudget(budget)

    // Savings Target
    val activeTargets: LiveData<List<SavingsTarget>> = dao.getActiveTargets()
    val allTargets: LiveData<List<SavingsTarget>> = dao.getAllTargets()

    suspend fun insertTarget(target: SavingsTarget) = dao.insertTarget(target)
    suspend fun updateTarget(target: SavingsTarget) = dao.updateTarget(target)
    suspend fun deleteTarget(target: SavingsTarget) = dao.deleteTarget(target)

    // Custom Menu Items
    val allCustomMenus: LiveData<List<CustomMenuItem>> = dao.getAllCustomMenus()

    suspend fun insertCustomMenu(item: CustomMenuItem) = dao.insertCustomMenu(item)
    suspend fun deleteCustomMenuById(id: Long) = dao.deleteCustomMenuById(id)

    // Reset all user financial records safely (triggers Room LiveData observers automatically)
    suspend fun clearAllFinancialData(): List<String> {
        val txImages = dao.getAllTransactionImagePaths()
        dao.deleteAllTransactions()
        dao.deleteAllBudgets()
        dao.deleteAllTargets()
        dao.deleteAllCustomMenus()
        return txImages
    }
}
