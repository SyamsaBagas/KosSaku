package com.bumbuhabang.kossaku.data.local

import androidx.lifecycle.LiveData
import androidx.room.*
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction

@Dao
interface KosSakuDao {

    // === Transactions ===
    @Insert
    suspend fun insertTransaction(transaction: Transaction)

    @Update
    suspend fun updateTransaction(transaction: Transaction)

    @Delete
    suspend fun deleteTransaction(transaction: Transaction)

    @Query("SELECT * FROM transactions WHERE id = :id LIMIT 1")
    suspend fun getTransactionByIdSync(id: Long): Transaction?

    @Query("SELECT * FROM transactions ORDER BY date DESC")
    fun getAllTransactions(): LiveData<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE date >= :startDate ORDER BY date DESC")
    suspend fun getTransactionsSinceSync(startDate: Long): List<Transaction>

    @Query("SELECT * FROM transactions WHERE date BETWEEN :startDate AND :endDate ORDER BY date DESC")
    fun getTransactionsBetween(startDate: Long, endDate: Long): LiveData<List<Transaction>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isExpense = 1 AND date BETWEEN :startDate AND :endDate")
    fun getTotalExpensesBetween(startDate: Long, endDate: Long): LiveData<Double>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isExpense = 1 AND date BETWEEN :startDate AND :endDate")
    suspend fun getTotalExpensesBetweenSync(startDate: Long, endDate: Long): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isExpense = 1 AND date >= :startDate")
    suspend fun getTotalExpensesSince(startDate: Long): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE isExpense = 0 AND date >= :startDate")
    suspend fun getTotalIncomeSince(startDate: Long): Double

    @Query("SELECT * FROM transactions WHERE isExpense = 1 ORDER BY date DESC LIMIT 20")
    fun getRecentExpenses(): LiveData<List<Transaction>>

    @Query("SELECT category, SUM(amount) as total FROM transactions WHERE isExpense = 1 AND date BETWEEN :startDate AND :endDate GROUP BY category")
    fun getExpensesByCategory(startDate: Long, endDate: Long): LiveData<List<CategoryTotal>>

    @Query("SELECT category, SUM(amount) as total FROM transactions WHERE isExpense = 1 AND date >= :startDate GROUP BY category ORDER BY total DESC")
    suspend fun getExpensesByCategorySinceSync(startDate: Long): List<CategoryTotal>

    // === Monthly Budget ===
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: MonthlyBudget)

    @Update
    suspend fun updateBudget(budget: MonthlyBudget)

    @Query("SELECT * FROM monthly_budget WHERE month = :month AND year = :year LIMIT 1")
    fun getBudget(month: Int, year: Int): LiveData<MonthlyBudget?>

    @Query("SELECT * FROM monthly_budget WHERE month = :month AND year = :year LIMIT 1")
    suspend fun getBudgetSync(month: Int, year: Int): MonthlyBudget?

    @Query("SELECT * FROM monthly_budget ORDER BY year DESC, month DESC, createdAt DESC LIMIT 1")
    fun getLatestBudget(): LiveData<MonthlyBudget?>

    @Query("SELECT * FROM monthly_budget ORDER BY year DESC, month DESC, createdAt DESC LIMIT 1")
    suspend fun getLatestBudgetSync(): MonthlyBudget?

    // === Savings Target ===
    @Insert
    suspend fun insertTarget(target: SavingsTarget)

    @Update
    suspend fun updateTarget(target: SavingsTarget)

    @Delete
    suspend fun deleteTarget(target: SavingsTarget)

    @Query("SELECT * FROM savings_targets WHERE isCompleted = 0 ORDER BY createdAt DESC")
    fun getActiveTargets(): LiveData<List<SavingsTarget>>

    @Query("SELECT * FROM savings_targets ORDER BY isCompleted ASC, createdAt DESC")
    fun getAllTargets(): LiveData<List<SavingsTarget>>

    // === Custom Menu Items ===
    @Insert
    suspend fun insertCustomMenu(item: CustomMenuItem)

    @Query("DELETE FROM custom_menu_items WHERE id = :id")
    suspend fun deleteCustomMenuById(id: Long)

    @Query("SELECT * FROM custom_menu_items ORDER BY createdAt DESC")
    fun getAllCustomMenus(): LiveData<List<CustomMenuItem>>

    // === Reset All Financial Data ===
    @Query("SELECT imagePath FROM transactions WHERE imagePath IS NOT NULL AND imagePath != ''")
    suspend fun getAllTransactionImagePaths(): List<String>

    @Query("DELETE FROM transactions")
    suspend fun deleteAllTransactions()

    @Query("DELETE FROM monthly_budget")
    suspend fun deleteAllBudgets()

    @Query("DELETE FROM savings_targets")
    suspend fun deleteAllTargets()

    @Query("DELETE FROM custom_menu_items")
    suspend fun deleteAllCustomMenus()
}

data class CategoryTotal(
    val category: String,
    val total: Double
)
