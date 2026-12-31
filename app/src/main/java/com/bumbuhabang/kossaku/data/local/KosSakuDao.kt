package com.bumbuhabang.kossaku.data.local

import androidx.lifecycle.LiveData
import androidx.room.*
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.model.UserAccount

@Dao
interface KosSakuDao {

    // === Users (Tabel PENGGUNA) ===
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertUser(user: UserAccount): Long

    @Update
    suspend fun updateUser(user: UserAccount)

    @Query("SELECT * FROM users WHERE LOWER(email) = LOWER(:email) LIMIT 1")
    suspend fun getUserByEmailSync(email: String): UserAccount?

    @Query("SELECT * FROM users WHERE firebaseUid = :firebaseUid LIMIT 1")
    suspend fun getUserByFirebaseUidSync(firebaseUid: String): UserAccount?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    suspend fun getUserByIdSync(id: Long): UserAccount?

    @Query("SELECT * FROM users WHERE id = :id LIMIT 1")
    fun getUserById(id: Long): LiveData<UserAccount?>

    @Query("SELECT * FROM users WHERE authProvider = 'GOOGLE' ORDER BY updatedAt DESC")
    suspend fun getSavedGoogleUsersSync(): List<UserAccount>

    @Query("SELECT * FROM users ORDER BY updatedAt DESC")
    suspend fun getAllUsersSync(): List<UserAccount>

    // === Transactions ===
    @Insert
    suspend fun insertTransaction(transaction: Transaction): Long

    @Update
    suspend fun updateTransaction(transaction: Transaction)

    @Delete
    suspend fun deleteTransaction(transaction: Transaction)

    @Query("SELECT * FROM transactions WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getTransactionByIdSync(id: Long, userId: Long = 1L): Transaction?

    @Query("SELECT * FROM transactions WHERE remoteId = :remoteId AND userId = :userId LIMIT 1")
    suspend fun getTransactionByRemoteIdSync(remoteId: String, userId: Long = 1L): Transaction?

    @Query("SELECT * FROM transactions WHERE userId = :userId ORDER BY date DESC")
    suspend fun getAllTransactionsSync(userId: Long = 1L): List<Transaction>

    @Query("SELECT * FROM transactions WHERE userId = :userId ORDER BY date DESC")
    fun getAllTransactions(userId: Long = 1L): LiveData<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND date >= :startDate ORDER BY date DESC")
    suspend fun getTransactionsSinceSync(startDate: Long, userId: Long = 1L): List<Transaction>

    @Query("SELECT * FROM transactions WHERE userId = :userId AND date BETWEEN :startDate AND :endDate ORDER BY date DESC")
    fun getTransactionsBetween(startDate: Long, endDate: Long, userId: Long = 1L): LiveData<List<Transaction>>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE userId = :userId AND isExpense = 1 AND date BETWEEN :startDate AND :endDate")
    fun getTotalExpensesBetween(startDate: Long, endDate: Long, userId: Long = 1L): LiveData<Double>

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE userId = :userId AND isExpense = 1 AND date BETWEEN :startDate AND :endDate")
    suspend fun getTotalExpensesBetweenSync(startDate: Long, endDate: Long, userId: Long = 1L): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE userId = :userId AND isExpense = 1 AND date >= :startDate")
    suspend fun getTotalExpensesSince(startDate: Long, userId: Long = 1L): Double

    @Query("SELECT COALESCE(SUM(amount), 0) FROM transactions WHERE userId = :userId AND isExpense = 0 AND date >= :startDate")
    suspend fun getTotalIncomeSince(startDate: Long, userId: Long = 1L): Double

    @Query("SELECT * FROM transactions WHERE userId = :userId AND isExpense = 1 ORDER BY date DESC LIMIT 20")
    fun getRecentExpenses(userId: Long = 1L): LiveData<List<Transaction>>

    @Query("SELECT category, SUM(amount) as total FROM transactions WHERE userId = :userId AND isExpense = 1 AND date BETWEEN :startDate AND :endDate GROUP BY category")
    fun getExpensesByCategory(startDate: Long, endDate: Long, userId: Long = 1L): LiveData<List<CategoryTotal>>

    @Query("SELECT category, SUM(amount) as total FROM transactions WHERE userId = :userId AND isExpense = 1 AND date >= :startDate GROUP BY category ORDER BY total DESC")
    suspend fun getExpensesByCategorySinceSync(startDate: Long, userId: Long = 1L): List<CategoryTotal>

    // === Monthly Budget ===
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertBudget(budget: MonthlyBudget): Long

    @Update
    suspend fun updateBudget(budget: MonthlyBudget)

    @Query("SELECT * FROM monthly_budget WHERE userId = :userId ORDER BY year DESC, month DESC, createdAt DESC")
    suspend fun getAllBudgetsSync(userId: Long = 1L): List<MonthlyBudget>

    @Query("SELECT * FROM monthly_budget WHERE remoteId = :remoteId AND userId = :userId LIMIT 1")
    suspend fun getBudgetByRemoteIdSync(remoteId: String, userId: Long = 1L): MonthlyBudget?

    @Query("SELECT * FROM monthly_budget WHERE userId = :userId AND month = :month AND year = :year LIMIT 1")
    fun getBudget(month: Int, year: Int, userId: Long = 1L): LiveData<MonthlyBudget?>

    @Query("SELECT * FROM monthly_budget WHERE userId = :userId AND month = :month AND year = :year LIMIT 1")
    suspend fun getBudgetSync(month: Int, year: Int, userId: Long = 1L): MonthlyBudget?

    @Query("SELECT * FROM monthly_budget WHERE userId = :userId ORDER BY year DESC, month DESC, createdAt DESC LIMIT 1")
    fun getLatestBudget(userId: Long = 1L): LiveData<MonthlyBudget?>

    @Query("SELECT * FROM monthly_budget WHERE userId = :userId ORDER BY year DESC, month DESC, createdAt DESC LIMIT 1")
    suspend fun getLatestBudgetSync(userId: Long = 1L): MonthlyBudget?

    // === Savings Target ===
    @Insert
    suspend fun insertTarget(target: SavingsTarget): Long

    @Update
    suspend fun updateTarget(target: SavingsTarget)

    @Delete
    suspend fun deleteTarget(target: SavingsTarget)

    @Query("SELECT * FROM savings_targets WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAllTargetsSync(userId: Long = 1L): List<SavingsTarget>

    @Query("SELECT * FROM savings_targets WHERE remoteId = :remoteId AND userId = :userId LIMIT 1")
    suspend fun getTargetByRemoteIdSync(remoteId: String, userId: Long = 1L): SavingsTarget?

    @Query("SELECT * FROM savings_targets WHERE userId = :userId AND isCompleted = 0 ORDER BY createdAt DESC")
    fun getActiveTargets(userId: Long = 1L): LiveData<List<SavingsTarget>>

    @Query("SELECT * FROM savings_targets WHERE userId = :userId ORDER BY isCompleted ASC, createdAt DESC")
    fun getAllTargets(userId: Long = 1L): LiveData<List<SavingsTarget>>

    // === Custom Menu Items ===
    @Insert
    suspend fun insertCustomMenu(item: CustomMenuItem): Long

    @Update
    suspend fun updateCustomMenu(item: CustomMenuItem)

    @Query("SELECT * FROM custom_menu_items WHERE id = :id AND userId = :userId LIMIT 1")
    suspend fun getCustomMenuByIdSync(id: Long, userId: Long = 1L): CustomMenuItem?

    @Query("SELECT * FROM custom_menu_items WHERE remoteId = :remoteId AND userId = :userId LIMIT 1")
    suspend fun getCustomMenuByRemoteIdSync(remoteId: String, userId: Long = 1L): CustomMenuItem?

    @Query("SELECT * FROM custom_menu_items WHERE userId = :userId ORDER BY createdAt DESC")
    suspend fun getAllCustomMenusSync(userId: Long = 1L): List<CustomMenuItem>

    @Query("DELETE FROM custom_menu_items WHERE id = :id AND userId = :userId")
    suspend fun deleteCustomMenuById(id: Long, userId: Long = 1L)

    @Query("SELECT * FROM custom_menu_items WHERE userId = :userId ORDER BY createdAt DESC")
    fun getAllCustomMenus(userId: Long = 1L): LiveData<List<CustomMenuItem>>

    // === Reset All Financial Data (Per Active User) ===
    @Query("SELECT imagePath FROM transactions WHERE userId = :userId AND imagePath IS NOT NULL AND imagePath != ''")
    suspend fun getAllTransactionImagePaths(userId: Long = 1L): List<String>

    @Query("DELETE FROM transactions WHERE userId = :userId")
    suspend fun deleteAllTransactions(userId: Long = 1L)

    @Query("DELETE FROM monthly_budget WHERE userId = :userId")
    suspend fun deleteAllBudgets(userId: Long = 1L)

    @Query("DELETE FROM savings_targets WHERE userId = :userId")
    suspend fun deleteAllTargets(userId: Long = 1L)

    @Query("DELETE FROM custom_menu_items WHERE userId = :userId")
    suspend fun deleteAllCustomMenus(userId: Long = 1L)

    // === Migrate Guest Data (userId = 0) into Newly Registered Account ===
    @Query("UPDATE transactions SET userId = :toUserId WHERE userId = :fromUserId")
    suspend fun migrateTransactionsUser(fromUserId: Long, toUserId: Long)

    @Query("UPDATE monthly_budget SET userId = :toUserId WHERE userId = :fromUserId")
    suspend fun migrateBudgetsUser(fromUserId: Long, toUserId: Long)

    @Query("UPDATE savings_targets SET userId = :toUserId WHERE userId = :fromUserId")
    suspend fun migrateTargetsUser(fromUserId: Long, toUserId: Long)

    @Query("UPDATE custom_menu_items SET userId = :toUserId WHERE userId = :fromUserId")
    suspend fun migrateCustomMenusUser(fromUserId: Long, toUserId: Long)
}

data class CategoryTotal(
    val category: String,
    val total: Double
)
