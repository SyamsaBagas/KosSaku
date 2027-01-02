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
import com.bumbuhabang.kossaku.data.remote.FirebaseSyncManager
import com.bumbuhabang.kossaku.util.PasswordHasher
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class KosSakuRepository(
    private val dao: KosSakuDao,
    private val firebaseSync: FirebaseSyncManager? = null,
    initialUserId: Long = GUEST_USER_ID
) {

    private val syncScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _activeUserId = MutableLiveData(initialUserId.coerceAtLeast(GUEST_USER_ID))
    val activeUserIdLiveData: LiveData<Long> = _activeUserId
    val activeUserId: Long get() = _activeUserId.value ?: GUEST_USER_ID

    val isCloudSyncEnabled: Boolean
        get() = firebaseSync?.isAvailable == true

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

    fun signOut() {
        firebaseSync?.signOut()
        setActiveUserIdImmediate(GUEST_USER_ID)
    }

    private suspend fun migrateGuestDataToUser(targetUserId: Long) {
        if (targetUserId <= GUEST_USER_ID) return
        dao.migrateTransactionsUser(GUEST_USER_ID, targetUserId)
        dao.migrateBudgetsUser(GUEST_USER_ID, targetUserId)
        dao.migrateTargetsUser(GUEST_USER_ID, targetUserId)
        dao.migrateCustomMenusUser(GUEST_USER_ID, targetUserId)
    }

    private suspend fun resolveActiveFirebaseUid(): String? {
        val sync = firebaseSync ?: return null
        if (!sync.isAvailable) return null
        val uid = activeUserId
        if (uid <= GUEST_USER_ID) return null
        val signedInUid = sync.currentFirebaseUid ?: return null
        val localUser = dao.getUserByIdSync(uid) ?: return null
        return if (localUser.firebaseUid == signedInUid) signedInUid else null
    }

    // === Authentication & Users (Hybrid: Firebase Auth + Room) ===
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

        val wasGuest = activeUserId == GUEST_USER_ID
        val now = System.currentTimeMillis()
        val passwordHash = PasswordHasher.hashPassword(rawPassword)

        val sync = firebaseSync
        if (sync != null && sync.isAvailable) {
            val fbResult = sync.registerWithEmail(cleanName, cleanEmail, rawPassword)
            val fbUser = fbResult.getOrElse { return Result.failure(it) }
            val firebaseUid = fbUser.uid

            val existing = dao.getUserByFirebaseUidSync(firebaseUid)
                ?: dao.getUserByEmailSync(cleanEmail)
            val saved = if (existing != null) {
                val updated = existing.copy(
                    name = cleanName,
                    email = cleanEmail,
                    passwordHash = passwordHash,
                    userType = userType,
                    authProvider = AuthProviderType.EMAIL,
                    campusOrNote = existing.campusOrNote.ifBlank { UserPersonaType.label(userType) },
                    firebaseUid = firebaseUid,
                    updatedAt = now
                )
                dao.updateUser(updated)
                updated
            } else {
                val account = UserAccount(
                    name = cleanName,
                    email = cleanEmail,
                    passwordHash = passwordHash,
                    userType = userType,
                    authProvider = AuthProviderType.EMAIL,
                    campusOrNote = UserPersonaType.label(userType),
                    firebaseUid = firebaseUid,
                    createdAt = now,
                    updatedAt = now
                )
                val newId = dao.insertUser(account)
                account.copy(id = newId)
            }

            if (wasGuest) {
                migrateGuestDataToUser(saved.id)
            }
            setActiveUserId(saved.id)
            val syncedUser = syncUserWithCloud(saved.id, firebaseUid, saved)
            return Result.success(syncedUser)
        }

        // Fallback lokal saat google-services.json belum dipasang
        val existing = dao.getUserByEmailSync(cleanEmail)
        if (existing != null) {
            val msg = if (existing.authProvider == AuthProviderType.GOOGLE) {
                "Email ini sudah terdaftar lewat Akun Google. Gunakan tombol Masuk dengan Google."
            } else {
                "Email sudah terdaftar. Silakan masuk dengan akun tersebut."
            }
            return Result.failure(IllegalStateException(msg))
        }

        val account = UserAccount(
            name = cleanName,
            email = cleanEmail,
            passwordHash = passwordHash,
            userType = userType,
            authProvider = AuthProviderType.EMAIL,
            campusOrNote = UserPersonaType.label(userType),
            createdAt = now,
            updatedAt = now
        )
        val newId = dao.insertUser(account)
        if (wasGuest) {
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

        val now = System.currentTimeMillis()
        val sync = firebaseSync
        if (sync != null && sync.isAvailable) {
            val fbResult = sync.loginWithEmail(cleanEmail, rawPassword)
            val fbUser = fbResult.getOrElse { return Result.failure(it) }
            val firebaseUid = fbUser.uid

            val existing = dao.getUserByFirebaseUidSync(firebaseUid)
                ?: dao.getUserByEmailSync(cleanEmail)
            val localUser = if (existing != null) {
                val updated = existing.copy(
                    firebaseUid = firebaseUid,
                    passwordHash = PasswordHasher.hashPassword(rawPassword),
                    updatedAt = now
                )
                dao.updateUser(updated)
                updated
            } else {
                val displayName = fbUser.displayName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: deriveDisplayNameFromEmail(cleanEmail)
                val created = UserAccount(
                    name = displayName,
                    email = cleanEmail,
                    passwordHash = PasswordHasher.hashPassword(rawPassword),
                    userType = UserPersonaType.MAHASISWA_PERANTAU,
                    authProvider = AuthProviderType.EMAIL,
                    campusOrNote = UserPersonaType.label(UserPersonaType.MAHASISWA_PERANTAU),
                    photoPath = fbUser.photoUrl?.toString(),
                    firebaseUid = firebaseUid,
                    createdAt = now,
                    updatedAt = now
                )
                val newId = dao.insertUser(created)
                created.copy(id = newId)
            }

            setActiveUserId(localUser.id)
            val syncedUser = syncUserWithCloud(localUser.id, firebaseUid, localUser)
            return Result.success(syncedUser)
        }

        // Fallback lokal saat google-services.json belum dipasang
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

        val updated = existing.copy(updatedAt = now)
        dao.updateUser(updated)
        setActiveUserId(updated.id)
        return Result.success(updated)
    }

    suspend fun signInWithGoogleAccount(
        email: String,
        suggestedName: String? = null,
        userType: String = UserPersonaType.MAHASISWA_PERANTAU,
        photoUrl: String? = null,
        idToken: String? = null
    ): Result<UserAccount> {
        val cleanEmail = email.trim().lowercase(Locale.ROOT)
        if (!cleanEmail.contains("@") || !cleanEmail.contains(".")) {
            return Result.failure(IllegalArgumentException("Email Google tidak valid"))
        }

        val wasGuest = activeUserId == GUEST_USER_ID
        val cleanPhotoUrl = photoUrl?.trim()?.takeIf { it.isNotEmpty() }
        val now = System.currentTimeMillis()

        val sync = firebaseSync
        var firebaseUid: String? = null
        if (sync != null && sync.isAvailable && !idToken.isNullOrBlank()) {
            val fbResult = sync.signInWithGoogleIdToken(idToken)
            val fbUser = fbResult.getOrElse { return Result.failure(it) }
            firebaseUid = fbUser.uid
        }

        val existing = firebaseUid?.let { dao.getUserByFirebaseUidSync(it) }
            ?: dao.getUserByEmailSync(cleanEmail)
        if (existing != null) {
            val resolvedPhoto = when {
                existing.photoPath.isNullOrBlank() -> cleanPhotoUrl
                existing.photoPath.startsWith("http", ignoreCase = true) && cleanPhotoUrl != null -> cleanPhotoUrl
                else -> existing.photoPath
            }
            val updated = existing.copy(
                photoPath = resolvedPhoto,
                firebaseUid = firebaseUid ?: existing.firebaseUid,
                updatedAt = now
            )
            dao.updateUser(updated)
            setActiveUserId(updated.id)
            val syncedUser = if (firebaseUid != null) {
                syncUserWithCloud(updated.id, firebaseUid, updated)
            } else {
                updated
            }
            return Result.success(syncedUser)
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
            firebaseUid = firebaseUid,
            createdAt = now,
            updatedAt = now
        )
        val newId = dao.insertUser(newUser)
        if (wasGuest) {
            migrateGuestDataToUser(newId)
        }
        val saved = newUser.copy(id = newId)
        setActiveUserId(newId)
        val syncedUser = if (firebaseUid != null) {
            syncUserWithCloud(saved.id, firebaseUid, saved)
        } else {
            saved
        }
        return Result.success(syncedUser)
    }

    suspend fun updateCurrentUserProfile(
        name: String,
        note: String,
        photoPath: String?
    ) {
        val existing = dao.getUserByIdSync(activeUserId) ?: return
        val updated = existing.copy(
            name = name.trim().ifBlank { existing.name },
            campusOrNote = note.trim(),
            photoPath = photoPath,
            updatedAt = System.currentTimeMillis()
        )
        dao.updateUser(updated)

        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch {
                firebaseSync?.upsertUserProfile(fbUid, updated)
            }
        }
    }

    /**
     * Sinkronisasi dua arah antara Room lokal & Cloud Firestore untuk akun yang sedang aktif.
     * Aman dipanggil saat aplikasi dibuka; langsung dilewati untuk Mode Tamu atau jika Firebase belum aktif.
     */
    suspend fun syncActiveUserWithCloud() {
        val fbUid = resolveActiveFirebaseUid() ?: return
        val localUser = dao.getUserByIdSync(activeUserId) ?: return
        syncUserWithCloud(localUser.id, fbUid, localUser)
    }

    private suspend fun syncUserWithCloud(
        localUserId: Long,
        firebaseUid: String,
        localUser: UserAccount
    ): UserAccount {
        val sync = firebaseSync ?: return localUser
        if (!sync.isAvailable) return localUser

        // Pastikan seluruh data lokal punya remoteId unik sebelum digabung dengan cloud.
        ensureLocalRemoteIds(localUserId)

        val snapshot = sync.fetchUserSnapshot(firebaseUid, localUserId)
        if (snapshot == null) {
            // Offline atau gagal tarik snapshot: tetap antrekan upload lokal (Firestore punya offline queue).
            pushAllLocalToCloud(localUserId, firebaseUid, localUser)
            return localUser
        }

        // 1. Merge Profil
        val resolvedUser = if (snapshot.profile != null && snapshot.profile.updatedAt > localUser.updatedAt) {
            val remoteProfile = snapshot.profile
            val mergedPhoto = when {
                localUser.photoPath != null && !localUser.photoPath.startsWith("http", ignoreCase = true) ->
                    localUser.photoPath
                !remoteProfile.photoUrl.isNullOrBlank() -> remoteProfile.photoUrl
                else -> localUser.photoPath
            }
            val updated = localUser.copy(
                name = remoteProfile.name.ifBlank { localUser.name },
                userType = remoteProfile.userType.ifBlank { localUser.userType },
                campusOrNote = remoteProfile.campusOrNote.ifBlank { localUser.campusOrNote },
                photoPath = mergedPhoto,
                firebaseUid = firebaseUid,
                updatedAt = remoteProfile.updatedAt
            )
            dao.updateUser(updated)
            updated
        } else {
            sync.upsertUserProfile(firebaseUid, localUser)
            localUser
        }

        // 2. Pull Transaksi (Cloud -> Room) + Push yang belum ada di Cloud
        val cloudTxIds = snapshot.transactions.map { it.remoteId }.toSet()
        for (remoteTx in snapshot.transactions) {
            val existing = dao.getTransactionByRemoteIdSync(remoteTx.remoteId, localUserId)
            if (existing == null) {
                dao.insertTransaction(remoteTx.copy(id = 0L, userId = localUserId))
            } else {
                dao.updateTransaction(
                    remoteTx.copy(
                        id = existing.id,
                        userId = localUserId,
                        imagePath = existing.imagePath
                    )
                )
            }
        }
        dao.getAllTransactionsSync(localUserId)
            .filter { it.remoteId.isNotBlank() && it.remoteId !in cloudTxIds }
            .forEach { sync.upsertTransaction(firebaseUid, it) }

        // 3. Pull Budget (Cloud -> Room) + Push yang belum ada di Cloud
        val cloudBudgetIds = snapshot.budgets.map { it.remoteId }.toSet()
        for (remoteBudget in snapshot.budgets) {
            val existing = dao.getBudgetByRemoteIdSync(remoteBudget.remoteId, localUserId)
                ?: dao.getBudgetSync(remoteBudget.month, remoteBudget.year, localUserId)
            if (existing == null) {
                dao.insertBudget(remoteBudget.copy(id = 0L, userId = localUserId))
            } else {
                dao.updateBudget(remoteBudget.copy(id = existing.id, userId = localUserId))
            }
        }
        dao.getAllBudgetsSync(localUserId)
            .filter { it.remoteId.isNotBlank() && it.remoteId !in cloudBudgetIds }
            .forEach { sync.upsertBudget(firebaseUid, it) }

        // 4. Pull Savings Targets (Cloud -> Room) + Push yang belum ada di Cloud
        val cloudTargetIds = snapshot.targets.map { it.remoteId }.toSet()
        for (remoteTarget in snapshot.targets) {
            val existing = dao.getTargetByRemoteIdSync(remoteTarget.remoteId, localUserId)
            if (existing == null) {
                dao.insertTarget(remoteTarget.copy(id = 0L, userId = localUserId))
            } else {
                dao.updateTarget(remoteTarget.copy(id = existing.id, userId = localUserId))
            }
        }
        dao.getAllTargetsSync(localUserId)
            .filter { it.remoteId.isNotBlank() && it.remoteId !in cloudTargetIds }
            .forEach { sync.upsertTarget(firebaseUid, it) }

        // 5. Pull Custom Menu Items (Cloud -> Room) + Push yang belum ada di Cloud
        val cloudMenuIds = snapshot.customMenus.map { it.remoteId }.toSet()
        for (remoteMenu in snapshot.customMenus) {
            val existing = dao.getCustomMenuByRemoteIdSync(remoteMenu.remoteId, localUserId)
            if (existing == null) {
                dao.insertCustomMenu(remoteMenu.copy(id = 0L, userId = localUserId))
            } else {
                dao.updateCustomMenu(remoteMenu.copy(id = existing.id, userId = localUserId))
            }
        }
        dao.getAllCustomMenusSync(localUserId)
            .filter { it.remoteId.isNotBlank() && it.remoteId !in cloudMenuIds }
            .forEach { sync.upsertCustomMenu(firebaseUid, it) }

        return resolvedUser
    }

    private suspend fun ensureLocalRemoteIds(localUserId: Long) {
        dao.getAllTransactionsSync(localUserId)
            .filter { it.remoteId.isBlank() }
            .forEach { dao.updateTransaction(it.copy(remoteId = newRemoteId())) }

        dao.getAllBudgetsSync(localUserId)
            .filter { it.remoteId.isBlank() }
            .forEach { dao.updateBudget(it.copy(remoteId = budgetRemoteId(it.year, it.month))) }

        dao.getAllTargetsSync(localUserId)
            .filter { it.remoteId.isBlank() }
            .forEach { dao.updateTarget(it.copy(remoteId = newRemoteId())) }

        dao.getAllCustomMenusSync(localUserId)
            .filter { it.remoteId.isBlank() }
            .forEach { dao.updateCustomMenu(it.copy(remoteId = newRemoteId())) }
    }

    private suspend fun pushAllLocalToCloud(
        localUserId: Long,
        firebaseUid: String,
        localUser: UserAccount
    ) {
        val sync = firebaseSync ?: return
        sync.upsertUserProfile(firebaseUid, localUser)
        dao.getAllTransactionsSync(localUserId).forEach { sync.upsertTransaction(firebaseUid, it) }
        dao.getAllBudgetsSync(localUserId).forEach { sync.upsertBudget(firebaseUid, it) }
        dao.getAllTargetsSync(localUserId).forEach { sync.upsertTarget(firebaseUid, it) }
        dao.getAllCustomMenusSync(localUserId).forEach { sync.upsertCustomMenu(firebaseUid, it) }
    }

    private fun newRemoteId(): String = UUID.randomUUID().toString()

    private fun budgetRemoteId(year: Int, month: Int): String = "budget_${year}_${month}"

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

    // === Transactions (Scoped to Active User + Cloud Sync) ===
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

    suspend fun insertTransaction(transaction: Transaction) {
        val prepared = transaction.copy(
            userId = activeUserId,
            remoteId = transaction.remoteId.ifBlank { newRemoteId() }
        )
        dao.insertTransaction(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertTransaction(fbUid, prepared) }
        }
    }

    suspend fun updateTransaction(transaction: Transaction) {
        val prepared = transaction.copy(
            userId = activeUserId,
            remoteId = transaction.remoteId.ifBlank { newRemoteId() }
        )
        dao.updateTransaction(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertTransaction(fbUid, prepared) }
        }
    }

    suspend fun deleteTransaction(transaction: Transaction) {
        val existingRemoteId = transaction.remoteId.ifBlank {
            dao.getTransactionByIdSync(transaction.id, activeUserId)?.remoteId.orEmpty()
        }
        dao.deleteTransaction(transaction)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null && existingRemoteId.isNotBlank()) {
            syncScope.launch { firebaseSync?.deleteTransaction(fbUid, existingRemoteId) }
        }
    }

    // === Budget (Scoped to Active User + Cloud Sync) ===
    fun getBudget(month: Int, year: Int): LiveData<MonthlyBudget?> =
        dao.getBudget(month, year, activeUserId)

    suspend fun getBudgetSync(month: Int, year: Int): MonthlyBudget? =
        dao.getBudgetSync(month, year, activeUserId)

    fun getLatestBudget(): LiveData<MonthlyBudget?> = _activeUserId.switchMap { uid ->
        dao.getLatestBudget(uid)
    }

    suspend fun getLatestBudgetSync(): MonthlyBudget? =
        dao.getLatestBudgetSync(activeUserId)

    suspend fun insertBudget(budget: MonthlyBudget) {
        val prepared = budget.copy(
            userId = activeUserId,
            remoteId = budget.remoteId.ifBlank { budgetRemoteId(budget.year, budget.month) }
        )
        dao.insertBudget(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertBudget(fbUid, prepared) }
        }
    }

    suspend fun updateBudget(budget: MonthlyBudget) {
        val prepared = budget.copy(
            userId = activeUserId,
            remoteId = budget.remoteId.ifBlank { budgetRemoteId(budget.year, budget.month) }
        )
        dao.updateBudget(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertBudget(fbUid, prepared) }
        }
    }

    // === Savings Target (Scoped to Active User + Cloud Sync) ===
    val activeTargets: LiveData<List<SavingsTarget>> = _activeUserId.switchMap { uid ->
        dao.getActiveTargets(uid)
    }
    val allTargets: LiveData<List<SavingsTarget>> = _activeUserId.switchMap { uid ->
        dao.getAllTargets(uid)
    }

    suspend fun insertTarget(target: SavingsTarget) {
        val prepared = target.copy(
            userId = activeUserId,
            remoteId = target.remoteId.ifBlank { newRemoteId() }
        )
        dao.insertTarget(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertTarget(fbUid, prepared) }
        }
    }

    suspend fun updateTarget(target: SavingsTarget) {
        val prepared = target.copy(
            userId = activeUserId,
            remoteId = target.remoteId.ifBlank { newRemoteId() }
        )
        dao.updateTarget(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertTarget(fbUid, prepared) }
        }
    }

    suspend fun deleteTarget(target: SavingsTarget) {
        dao.deleteTarget(target)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null && target.remoteId.isNotBlank()) {
            syncScope.launch { firebaseSync?.deleteTarget(fbUid, target.remoteId) }
        }
    }

    // === Custom Menu Items (Scoped to Active User + Cloud Sync) ===
    val allCustomMenus: LiveData<List<CustomMenuItem>> = _activeUserId.switchMap { uid ->
        dao.getAllCustomMenus(uid)
    }

    suspend fun insertCustomMenu(item: CustomMenuItem) {
        val prepared = item.copy(
            userId = activeUserId,
            remoteId = item.remoteId.ifBlank { newRemoteId() }
        )
        dao.insertCustomMenu(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertCustomMenu(fbUid, prepared) }
        }
    }

    suspend fun updateCustomMenu(item: CustomMenuItem) {
        val existing = dao.getCustomMenuByIdSync(item.id, activeUserId)
        val prepared = item.copy(
            userId = activeUserId,
            createdAt = existing?.createdAt ?: item.createdAt,
            remoteId = item.remoteId.ifBlank { existing?.remoteId.orEmpty().ifBlank { newRemoteId() } }
        )
        dao.updateCustomMenu(prepared)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.upsertCustomMenu(fbUid, prepared) }
        }
    }

    suspend fun getCustomMenuByIdSync(id: Long): CustomMenuItem? =
        dao.getCustomMenuByIdSync(id, activeUserId)

    suspend fun deleteCustomMenuById(id: Long): String? {
        val existing = dao.getCustomMenuByIdSync(id, activeUserId)
        val existingRemoteId = existing?.remoteId.orEmpty()
        val localImage = existing?.imageUrl?.takeIf { it.isNotBlank() && !it.startsWith("http", ignoreCase = true) }
        dao.deleteCustomMenuById(id, activeUserId)
        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null && existingRemoteId.isNotBlank()) {
            syncScope.launch { firebaseSync?.deleteCustomMenu(fbUid, existingRemoteId) }
        }
        return localImage
    }

    // === Reset all user financial records safely ===
    suspend fun clearAllFinancialData(): List<String> {
        val uid = activeUserId
        val txImages = dao.getAllTransactionImagePaths(uid)
        dao.deleteAllTransactions(uid)
        dao.deleteAllBudgets(uid)
        dao.deleteAllTargets(uid)
        dao.deleteAllCustomMenus(uid)

        val fbUid = resolveActiveFirebaseUid()
        if (fbUid != null) {
            syncScope.launch { firebaseSync?.clearAllFinancialData(fbUid) }
        }
        return txImages
    }

    companion object {
        const val GUEST_USER_ID = 0L
    }
}
