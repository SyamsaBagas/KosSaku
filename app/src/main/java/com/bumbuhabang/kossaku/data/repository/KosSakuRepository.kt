package com.bumbuhabang.kossaku.data.repository

import androidx.lifecycle.LiveData
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.switchMap
import com.bumbuhabang.kossaku.data.local.CategoryTotal
import com.bumbuhabang.kossaku.data.local.KosSakuDao
import com.bumbuhabang.kossaku.data.model.AuthProviderType
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.model.UserAccount
import com.bumbuhabang.kossaku.data.model.UserPersonaType
import com.bumbuhabang.kossaku.util.PasswordHasher
import java.util.Locale

class KosSakuRepository(
    private val dao: KosSakuDao,
    initialUserId: Long = GUEST_USER_ID
) {

    private val _activeUserId = MutableLiveData(initialUserId.coerceAtLeast(GUEST_USER_ID))
    val activeUserIdLiveData: LiveData<Long> = _activeUserId
    val activeUserId: Long get() = _activeUserId.value ?: GUEST_USER_ID

    fun setActiveUserId(userId: Long) {
        val safeId = userId.coerceAtLeast(GUEST_USER_ID)
        if (_activeUserId.value != safeId) {
            _activeUserId.postValue(safeId)
        }
    }

    fun setActiveUserIdImmediate(userId: Long) {
        val safeId = userId.coerceAtLeast(GUEST_USER_ID)
        if (_activeUserId.value != safeId) {
            _activeUserId.value = safeId
        }
    }

    private suspend fun migrateGuestDataToUser(targetUserId: Long) {
        if (targetUserId <= GUEST_USER_ID) return
        dao.migrateTransactionsUser(GUEST_USER_ID, targetUserId)
        dao.migrateBudgetsUser(GUEST_USER_ID, targetUserId)
        dao.migrateTargetsUser(GUEST_USER_ID, targetUserId)
        dao.migrateCustomMenusUser(GUEST_USER_ID, targetUserId)
    }

    // === Authentication & Users (Tabel PENGGUNA) ===
    val currentUser: LiveData<UserAccount?> = _activeUserId.switchMap { uid ->
        dao.getUserById(uid)
    }

    suspend fun getCurrentUserSync(): UserAccount? =
        dao.getUserByIdSync(activeUserId)

    suspend fun getSavedGoogleUsersSync(): List<UserAccount> =
        dao.getSavedGoogleUsersSync()

    suspend fun registerWithEmail(
        name: String,
        email: String,
        rawPassword: String,
        userType: String
    ): Result<UserAccount> {
        val cleanName = name.trim()
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanName.isBlank()) {
            return Result.failure(IllegalArgumentException("Nama tidak boleh kosong"))
        }
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Format email tidak valid"))
        }
        if (rawPassword.length < 6) {
            return Result.failure(IllegalArgumentException("Kata sandi minimal 6 karakter"))
        }

        val existing = dao.getUserByEmailSync(cleanEmail)
        if (existing != null) {
            val msg = if (existing.authProvider == AuthProviderType.GOOGLE) {
                "Email ini sudah terdaftar lewat Akun Google. Gunakan tombol Masuk dengan Google."
            } else {
                "Email sudah terdaftar. Silakan masuk dengan akun tersebut."
            }
            return Result.failure(IllegalStateException(msg))
        }

        val now = System.currentTimeMillis()
        val account = UserAccount(
            name = cleanName,
            email = cleanEmail,
            passwordHash = PasswordHasher.hashPassword(rawPassword),
            userType = userType,
            authProvider = AuthProviderType.EMAIL,
            campusOrNote = UserPersonaType.label(userType),
            createdAt = now,
            updatedAt = now
        )
        val newId = dao.insertUser(account)
        if (activeUserId == GUEST_USER_ID) {
            migrateGuestDataToUser(newId)
        }
        val saved = account.copy(id = newId)
        setActiveUserId(newId)
        return Result.success(saved)
    }

    suspend fun loginWithEmail(email: String, rawPassword: String): Result<UserAccount> {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (cleanEmail.isBlank() || rawPassword.isBlank()) {
            return Result.failure(IllegalArgumentException("Masukkan email dan kata sandi"))
        }
        val existing = dao.getUserByEmailSync(cleanEmail)
            ?: return Result.failure(IllegalArgumentException("Akun belum terdaftar. Silakan daftar terlebih dahulu."))

        if (existing.authProvider == AuthProviderType.GOOGLE && existing.passwordHash.isBlank()) {
            return Result.failure(
                IllegalStateException("Akun ini dibuat menggunakan Google. Ketuk 'Lanjutkan dengan Akun Google'.")
            )
        }
        if (!PasswordHasher.verifyPassword(rawPassword, existing.passwordHash)) {
            return Result.failure(IllegalArgumentException("Email atau kata sandi salah"))
        }

        val updated = existing.copy(updatedAt = System.currentTimeMillis())
        dao.updateUser(updated)
        setActiveUserId(updated.id)
        return Result.success(updated)
    }

    suspend fun signInWithGoogleAccount(
        email: String,
        suggestedName: String? = null,
        userType: String = UserPersonaType.MAHASISWA_PERANTAU,
        photoUrl: String? = null
    ): Result<UserAccount> {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Email Google tidak valid"))
        }

        val cleanPhotoUrl = photoUrl?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()
        val existing = dao.getUserByEmailSync(cleanEmail)
        if (existing != null) {
            val resolvedPhoto = when {
                existing.photoPath.isNullOrBlank() -> cleanPhotoUrl
                existing.photoPath.startsWith("http", ignoreCase = true) && cleanPhotoUrl != null -> cleanPhotoUrl
                else -> existing.photoPath
            }
            val updated = existing.copy(
                photoPath = resolvedPhoto,
                updatedAt = now
            )
            dao.updateUser(updated)
            setActiveUserId(updated.id)
            return Result.success(updated)
        }

        val derivedName = suggestedName?.trim()?.takeIf { it.isNotEmpty() }
            ?: deriveDisplayNameFromEmail(cleanEmail)

        val newUser = UserAccount(
            name = derivedName,
            email = cleanEmail,
            passwordHash = "",
            userType = userType,
            authProvider = AuthProviderType.GOOGLE,
            campusOrNote = UserPersonaType.label(userType),
            photoPath = cleanPhotoUrl,
            createdAt = now,
            updatedAt = now
        )
        val newId = dao.insertUser(newUser)
        if (activeUserId == GUEST_USER_ID) {
            migrateGuestDataToUser(newId)
        }
        val saved = newUser.copy(id = newId)
        setActiveUserId(newId)
        return Result.success(saved)
    }

    suspend fun updateCurrentUserProfile(
        name: String,
        note: String,
        photoPath: String?
    ) {
        val existing = dao.getUserByIdSync(activeUserId) ?: return
        dao.updateUser(
            existing.copy(
                name = name.trim().ifBlank { existing.name },
                campusOrNote = note.trim(),
                photoPath = photoPath,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    private fun deriveDisplayNameFromEmail(email: String): String {
        val localPart = email.substringBefore("@")
            .replace('.', ' ')
            .replace('_', ' ')
            .replace('-', ' ')
            .trim()
        if (localPart.isBlank()) return "Anak Kos"
        return localPart.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .joinToString(" ") { word ->
                val cleaned = word.trimEnd { it.isDigit() }.ifBlank { word }
                cleaned.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(Locale.ROOT) else ch.toString()
                }
            }
            .ifBlank { "Anak Kos" }
    }

    // === Transactions (Scoped to Active User) ===
    val allTransactions: LiveData<List<Transaction>> = _activeUserId.switchMap { uid ->
        dao.getAllTransactions(uid)
    }
    val recentExpenses: LiveData<List<Transaction>> = _activeUserId.switchMap { uid ->
        dao.getRecentExpenses(uid)
    }

    suspend fun getTransactionByIdSync(id: Long): Transaction? =
        dao.getTransactionByIdSync(id, activeUserId)

    suspend fun getTransactionsSinceSync(startDate: Long): List<Transaction> =
        dao.getTransactionsSinceSync(startDate, activeUserId)

    fun getTransactionsBetween(start: Long, end: Long): LiveData<List<Transaction>> =
        dao.getTransactionsBetween(start, end, activeUserId)

    fun getTotalExpensesBetween(start: Long, end: Long): LiveData<Double> =
        dao.getTotalExpensesBetween(start, end, activeUserId)

    suspend fun getTotalExpensesBetweenSync(start: Long, end: Long): Double =
        dao.getTotalExpensesBetweenSync(start, end, activeUserId)

    suspend fun getTotalExpensesSince(start: Long): Double =
        dao.getTotalExpensesSince(start, activeUserId)

    suspend fun getTotalIncomeSince(start: Long): Double =
        dao.getTotalIncomeSince(start, activeUserId)

    fun getExpensesByCategory(start: Long, end: Long): LiveData<List<CategoryTotal>> =
        dao.getExpensesByCategory(start, end, activeUserId)

    suspend fun getExpensesByCategorySinceSync(start: Long): List<CategoryTotal> =
        dao.getExpensesByCategorySinceSync(start, activeUserId)

    suspend fun insertTransaction(transaction: Transaction) =
        dao.insertTransaction(transaction.copy(userId = activeUserId))

    suspend fun updateTransaction(transaction: Transaction) =
        dao.updateTransaction(transaction.copy(userId = activeUserId))

    suspend fun deleteTransaction(transaction: Transaction) =
        dao.deleteTransaction(transaction)

    // === Budget (Scoped to Active User) ===
    fun getBudget(month: Int, year: Int): LiveData<MonthlyBudget?> =
        dao.getBudget(month, year, activeUserId)

    suspend fun getBudgetSync(month: Int, year: Int): MonthlyBudget? =
        dao.getBudgetSync(month, year, activeUserId)

    fun getLatestBudget(): LiveData<MonthlyBudget?> = _activeUserId.switchMap { uid ->
        dao.getLatestBudget(uid)
    }

    suspend fun getLatestBudgetSync(): MonthlyBudget? =
        dao.getLatestBudgetSync(activeUserId)

    suspend fun insertBudget(budget: MonthlyBudget) =
        dao.insertBudget(budget.copy(userId = activeUserId))

    suspend fun updateBudget(budget: MonthlyBudget) =
        dao.updateBudget(budget.copy(userId = activeUserId))

    // === Savings Target (Scoped to Active User) ===
    val activeTargets: LiveData<List<SavingsTarget>> = _activeUserId.switchMap { uid ->
        dao.getActiveTargets(uid)
    }
    val allTargets: LiveData<List<SavingsTarget>> = _activeUserId.switchMap { uid ->
        dao.getAllTargets(uid)
    }

    suspend fun insertTarget(target: SavingsTarget) =
        dao.insertTarget(target.copy(userId = activeUserId))

    suspend fun updateTarget(target: SavingsTarget) =
        dao.updateTarget(target.copy(userId = activeUserId))

    suspend fun deleteTarget(target: SavingsTarget) =
        dao.deleteTarget(target)

    // === Custom Menu Items (Scoped to Active User) ===
    val allCustomMenus: LiveData<List<CustomMenuItem>> = _activeUserId.switchMap { uid ->
        dao.getAllCustomMenus(uid)
    }

    suspend fun insertCustomMenu(item: CustomMenuItem) =
        dao.insertCustomMenu(item.copy(userId = activeUserId))

    suspend fun deleteCustomMenuById(id: Long) =
        dao.deleteCustomMenuById(id, activeUserId)

    // === Reset all user financial records safely ===
    suspend fun clearAllFinancialData(): List<String> {
        val uid = activeUserId
        val txImages = dao.getAllTransactionImagePaths(uid)
        dao.deleteAllTransactions(uid)
        dao.deleteAllBudgets(uid)
        dao.deleteAllTargets(uid)
        dao.deleteAllCustomMenus(uid)
        return txImages
    }

    companion object {
        const val GUEST_USER_ID = 0L
    }
}
