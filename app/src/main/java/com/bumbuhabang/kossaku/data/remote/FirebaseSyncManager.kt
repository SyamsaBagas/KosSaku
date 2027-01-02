package com.bumbuhabang.kossaku.data.remote

import android.content.Context
import android.util.Log
import com.bumbuhabang.kossaku.data.model.AuthProviderType
import com.bumbuhabang.kossaku.data.model.CustomMenuItem
import com.bumbuhabang.kossaku.data.model.CycleType
import com.bumbuhabang.kossaku.data.model.MonthlyBudget
import com.bumbuhabang.kossaku.data.model.SavingsTarget
import com.bumbuhabang.kossaku.data.model.Transaction
import com.bumbuhabang.kossaku.data.model.UserAccount
import com.bumbuhabang.kossaku.data.model.UserPersonaType
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.tasks.await

data class CloudUserProfile(
    val uid: String,
    val name: String,
    val email: String,
    val userType: String,
    val authProvider: String,
    val campusOrNote: String,
    val photoUrl: String?,
    val createdAt: Long,
    val updatedAt: Long
)

data class CloudUserSnapshot(
    val profile: CloudUserProfile?,
    val transactions: List<Transaction>,
    val budgets: List<MonthlyBudget>,
    val targets: List<SavingsTarget>,
    val customMenus: List<CustomMenuItem>
)

/**
 * Pengelola integrasi Firebase Authentication & Cloud Firestore.
 *
 * Dirancang aman untuk mode hybrid/offline:
 * - Jika `app/google-services.json` belum dipasang, [isAvailable] bernilai `false` dan seluruh
 *   operasi cloud otomatis dilewati tanpa menyebabkan crash.
 * - Jika sudah terkonfigurasi, data setiap pengguna disimpan terisolasi pada `users/{uid}/...`.
 */
class FirebaseSyncManager(context: Context) {

    private val appContext: Context = context.applicationContext

    val isAvailable: Boolean
        get() = runCatching {
            FirebaseApp.getApps(appContext).isNotEmpty() || FirebaseApp.initializeApp(appContext) != null
        }.getOrDefault(false)

    private val auth: FirebaseAuth?
        get() = if (isAvailable) runCatching { FirebaseAuth.getInstance() }.getOrNull() else null

    private val firestore: FirebaseFirestore?
        get() = if (isAvailable) runCatching { FirebaseFirestore.getInstance() }.getOrNull() else null

    val currentFirebaseUser: FirebaseUser?
        get() = auth?.currentUser

    val currentFirebaseUid: String?
        get() = auth?.currentUser?.uid

    // === Firebase Authentication ===

    suspend fun registerWithEmail(
        name: String,
        email: String,
        password: String
    ): Result<FirebaseUser> {
        val firebaseAuth = auth
            ?: return Result.failure(IllegalStateException("Firebase belum dikonfigurasi"))
        return try {
            val authResult = firebaseAuth.createUserWithEmailAndPassword(email, password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Gagal membuat akun Firebase"))
            runCatching {
                val profileUpdate = UserProfileChangeRequest.Builder()
                    .setDisplayName(name)
                    .build()
                user.updateProfile(profileUpdate).await()
            }
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e)))
        }
    }

    suspend fun loginWithEmail(email: String, password: String): Result<FirebaseUser> {
        val firebaseAuth = auth
            ?: return Result.failure(IllegalStateException("Firebase belum dikonfigurasi"))
        return try {
            val authResult = firebaseAuth.signInWithEmailAndPassword(email, password).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Gagal masuk dengan akun Firebase"))
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e)))
        }
    }

    suspend fun signInWithGoogleIdToken(idToken: String): Result<FirebaseUser> {
        val firebaseAuth = auth
            ?: return Result.failure(IllegalStateException("Firebase belum dikonfigurasi"))
        return try {
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            val authResult = firebaseAuth.signInWithCredential(credential).await()
            val user = authResult.user
                ?: return Result.failure(IllegalStateException("Gagal autentikasi Google di Firebase"))
            Result.success(user)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(mapAuthError(e)))
        }
    }

    fun signOut() {
        runCatching { auth?.signOut() }
    }

    // === Cloud Firestore: Upsert & Delete ===

    suspend fun upsertUserProfile(uid: String, user: UserAccount) {
        val db = firestore ?: return
        val remotePhoto = user.photoPath?.takeIf { it.startsWith("http", ignoreCase = true) }
        val payload = hashMapOf<String, Any?>(
            "name" to user.name,
            "email" to user.email,
            "userType" to user.userType,
            "authProvider" to user.authProvider,
            "campusOrNote" to user.campusOrNote,
            "photoUrl" to remotePhoto,
            "createdAt" to user.createdAt,
            "updatedAt" to user.updatedAt
        )
        runCatching {
            db.collection(COLLECTION_USERS)
                .document(uid)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Gagal sinkron profil ke Firestore", it) }
    }

    suspend fun upsertTransaction(uid: String, tx: Transaction) {
        val db = firestore ?: return
        val docId = tx.remoteId.ifBlank { return }
        val payload = hashMapOf<String, Any?>(
            "remoteId" to docId,
            "amount" to tx.amount,
            "category" to tx.category,
            "description" to tx.description,
            "date" to tx.date,
            "isExpense" to tx.isExpense,
            "updatedAt" to System.currentTimeMillis()
        )
        runCatching {
            userDoc(db, uid).collection(SUB_TRANSACTIONS)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Gagal sinkron transaksi $docId", it) }
    }

    suspend fun deleteTransaction(uid: String, remoteId: String) {
        val db = firestore ?: return
        if (remoteId.isBlank()) return
        runCatching {
            userDoc(db, uid).collection(SUB_TRANSACTIONS)
                .document(remoteId)
                .delete()
                .await()
        }.onFailure { Log.w(TAG, "Gagal hapus transaksi $remoteId di Firestore", it) }
    }

    suspend fun upsertBudget(uid: String, budget: MonthlyBudget) {
        val db = firestore ?: return
        val docId = budget.remoteId.ifBlank { return }
        val payload = hashMapOf<String, Any?>(
            "remoteId" to docId,
            "totalBudget" to budget.totalBudget,
            "currentBalance" to budget.currentBalance,
            "balanceSetAt" to budget.balanceSetAt,
            "cycleType" to budget.cycleType,
            "cycleIntervalDays" to budget.cycleIntervalDays,
            "cycleStartAt" to budget.cycleStartAt,
            "brankasAmount" to budget.brankasAmount,
            "fixedCostAmount" to budget.fixedCostAmount,
            "isBrankasLocked" to budget.isBrankasLocked,
            "paydayDay" to budget.paydayDay,
            "month" to budget.month,
            "year" to budget.year,
            "nextPayday" to budget.nextPayday,
            "createdAt" to budget.createdAt,
            "carryOverAmount" to budget.carryOverAmount,
            "carryOverDate" to budget.carryOverDate,
            "leftoverCheckedDay" to budget.leftoverCheckedDay,
            "updatedAt" to System.currentTimeMillis()
        )
        runCatching {
            userDoc(db, uid).collection(SUB_BUDGETS)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Gagal sinkron budget $docId", it) }
    }

    suspend fun upsertTarget(uid: String, target: SavingsTarget) {
        val db = firestore ?: return
        val docId = target.remoteId.ifBlank { return }
        val payload = hashMapOf<String, Any?>(
            "remoteId" to docId,
            "name" to target.name,
            "targetAmount" to target.targetAmount,
            "savedAmount" to target.savedAmount,
            "iconEmoji" to target.iconEmoji,
            "isCompleted" to target.isCompleted,
            "createdAt" to target.createdAt,
            "updatedAt" to System.currentTimeMillis()
        )
        runCatching {
            userDoc(db, uid).collection(SUB_TARGETS)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Gagal sinkron target $docId", it) }
    }

    suspend fun deleteTarget(uid: String, remoteId: String) {
        val db = firestore ?: return
        if (remoteId.isBlank()) return
        runCatching {
            userDoc(db, uid).collection(SUB_TARGETS)
                .document(remoteId)
                .delete()
                .await()
        }.onFailure { Log.w(TAG, "Gagal hapus target $remoteId di Firestore", it) }
    }

    suspend fun upsertCustomMenu(uid: String, item: CustomMenuItem) {
        val db = firestore ?: return
        val docId = item.remoteId.ifBlank { return }
        val remoteImageUrl = item.imageUrl.takeIf { it.startsWith("http", ignoreCase = true) }.orEmpty()
        val payload = hashMapOf<String, Any?>(
            "remoteId" to docId,
            "name" to item.name,
            "price" to item.price,
            "category" to item.category,
            "isTanggalTua" to item.isTanggalTua,
            "imageUrl" to remoteImageUrl,
            "contentType" to item.contentType,
            "ingredients" to item.ingredients,
            "recipeSteps" to item.recipeSteps,
            "recommendationNote" to item.recommendationNote,
            "createdAt" to item.createdAt,
            "updatedAt" to System.currentTimeMillis()
        )
        runCatching {
            userDoc(db, uid).collection(SUB_CUSTOM_MENUS)
                .document(docId)
                .set(payload, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Gagal sinkron menu $docId", it) }
    }

    suspend fun deleteCustomMenu(uid: String, remoteId: String) {
        val db = firestore ?: return
        if (remoteId.isBlank()) return
        runCatching {
            userDoc(db, uid).collection(SUB_CUSTOM_MENUS)
                .document(remoteId)
                .delete()
                .await()
        }.onFailure { Log.w(TAG, "Gagal hapus menu $remoteId di Firestore", it) }
    }

    suspend fun clearAllFinancialData(uid: String) {
        val db = firestore ?: return
        val subCollections = listOf(SUB_TRANSACTIONS, SUB_BUDGETS, SUB_TARGETS, SUB_CUSTOM_MENUS)
        for (sub in subCollections) {
            runCatching {
                val snap = userDoc(db, uid).collection(sub).get().await()
                if (!snap.isEmpty) {
                    snap.documents.chunked(400).forEach { chunk ->
                        val batch = db.batch()
                        chunk.forEach { doc -> batch.delete(doc.reference) }
                        batch.commit().await()
                    }
                }
            }.onFailure { Log.w(TAG, "Gagal bersihkan koleksi $sub di Firestore", it) }
        }
    }

    // === Cloud Firestore: Pull Snapshot ===

    suspend fun fetchUserSnapshot(uid: String, localUserId: Long): CloudUserSnapshot? {
        val db = firestore ?: return null
        return runCatching {
            val uDoc = userDoc(db, uid)
            val profileDoc = uDoc.get().await()
            val txSnap = uDoc.collection(SUB_TRANSACTIONS).get().await()
            val budgetSnap = uDoc.collection(SUB_BUDGETS).get().await()
            val targetSnap = uDoc.collection(SUB_TARGETS).get().await()
            val menuSnap = uDoc.collection(SUB_CUSTOM_MENUS).get().await()

            CloudUserSnapshot(
                profile = if (profileDoc.exists()) profileDoc.toCloudProfile(uid) else null,
                transactions = txSnap.documents.mapNotNull { it.toTransaction(localUserId) },
                budgets = budgetSnap.documents.mapNotNull { it.toMonthlyBudget(localUserId) },
                targets = targetSnap.documents.mapNotNull { it.toSavingsTarget(localUserId) },
                customMenus = menuSnap.documents.mapNotNull { it.toCustomMenuItem(localUserId) }
            )
        }.onFailure {
            Log.w(TAG, "Gagal mengambil data cloud dari Firestore", it)
        }.getOrNull()
    }

    private fun userDoc(db: FirebaseFirestore, uid: String) =
        db.collection(COLLECTION_USERS).document(uid)

    private fun DocumentSnapshot.toCloudProfile(uid: String): CloudUserProfile {
        return CloudUserProfile(
            uid = uid,
            name = getString("name").orEmpty(),
            email = getString("email").orEmpty(),
            userType = getString("userType") ?: UserPersonaType.MAHASISWA_PERANTAU,
            authProvider = getString("authProvider") ?: AuthProviderType.EMAIL,
            campusOrNote = getString("campusOrNote").orEmpty(),
            photoUrl = getString("photoUrl"),
            createdAt = getLong("createdAt") ?: System.currentTimeMillis(),
            updatedAt = getLong("updatedAt") ?: System.currentTimeMillis()
        )
    }

    private fun DocumentSnapshot.toTransaction(localUserId: Long): Transaction? {
        val amount = getDouble("amount") ?: return null
        return Transaction(
            id = 0L,
            userId = localUserId,
            amount = amount,
            category = getString("category") ?: "lainnya",
            description = getString("description").orEmpty(),
            imagePath = null,
            date = getLong("date") ?: System.currentTimeMillis(),
            isExpense = getBoolean("isExpense") ?: true,
            remoteId = getString("remoteId").orEmpty().ifBlank { id }
        )
    }

    private fun DocumentSnapshot.toMonthlyBudget(localUserId: Long): MonthlyBudget? {
        val totalBudget = getDouble("totalBudget") ?: return null
        val month = getLong("month")?.toInt() ?: return null
        val year = getLong("year")?.toInt() ?: return null
        val nextPayday = getLong("nextPayday") ?: return null
        return MonthlyBudget(
            id = 0L,
            userId = localUserId,
            totalBudget = totalBudget,
            currentBalance = getDouble("currentBalance") ?: totalBudget,
            balanceSetAt = getLong("balanceSetAt") ?: System.currentTimeMillis(),
            cycleType = getString("cycleType") ?: CycleType.BULANAN,
            cycleIntervalDays = getLong("cycleIntervalDays")?.toInt() ?: 30,
            cycleStartAt = getLong("cycleStartAt") ?: System.currentTimeMillis(),
            brankasAmount = getDouble("brankasAmount") ?: 0.0,
            fixedCostAmount = getDouble("fixedCostAmount") ?: 0.0,
            isBrankasLocked = getBoolean("isBrankasLocked") ?: true,
            paydayDay = getLong("paydayDay")?.toInt() ?: 1,
            month = month,
            year = year,
            nextPayday = nextPayday,
            createdAt = getLong("createdAt") ?: System.currentTimeMillis(),
            carryOverAmount = getDouble("carryOverAmount") ?: 0.0,
            carryOverDate = getLong("carryOverDate") ?: 0L,
            leftoverCheckedDay = getLong("leftoverCheckedDay") ?: 0L,
            remoteId = getString("remoteId").orEmpty().ifBlank { id }
        )
    }

    private fun DocumentSnapshot.toSavingsTarget(localUserId: Long): SavingsTarget? {
        val name = getString("name") ?: return null
        val targetAmount = getDouble("targetAmount") ?: return null
        return SavingsTarget(
            id = 0L,
            userId = localUserId,
            name = name,
            targetAmount = targetAmount,
            savedAmount = getDouble("savedAmount") ?: 0.0,
            iconEmoji = getString("iconEmoji") ?: "Elektronik",
            isCompleted = getBoolean("isCompleted") ?: false,
            createdAt = getLong("createdAt") ?: System.currentTimeMillis(),
            remoteId = getString("remoteId").orEmpty().ifBlank { id }
        )
    }

    private fun DocumentSnapshot.toCustomMenuItem(localUserId: Long): CustomMenuItem? {
        val name = getString("name") ?: return null
        val price = getDouble("price") ?: return null
        return CustomMenuItem(
            id = 0L,
            userId = localUserId,
            name = name,
            price = price,
            category = getString("category") ?: "makan_siang",
            isTanggalTua = getBoolean("isTanggalTua") ?: false,
            imageUrl = getString("imageUrl").orEmpty(),
            contentType = getString("contentType") ?: com.bumbuhabang.kossaku.data.model.MenuContentType.REKOMENDASI,
            ingredients = getString("ingredients").orEmpty(),
            recipeSteps = getString("recipeSteps").orEmpty(),
            recommendationNote = getString("recommendationNote").orEmpty(),
            createdAt = getLong("createdAt") ?: System.currentTimeMillis(),
            remoteId = getString("remoteId").orEmpty().ifBlank { id }
        )
    }

    private fun mapAuthError(e: Exception): String {
        val code = (e as? FirebaseAuthException)?.errorCode.orEmpty()
        return when (code) {
            "ERROR_INVALID_CREDENTIAL",
            "ERROR_WRONG_PASSWORD",
            "ERROR_USER_NOT_FOUND" -> "Email atau kata sandi salah."
            "ERROR_EMAIL_ALREADY_IN_USE" -> "Email sudah terdaftar. Silakan masuk dengan akun tersebut."
            "ERROR_WEAK_PASSWORD" -> "Kata sandi terlalu lemah (minimal 6 karakter)."
            "ERROR_INVALID_EMAIL" -> "Format email tidak valid."
            "ERROR_USER_DISABLED" -> "Akun ini dinonaktifkan."
            "ERROR_TOO_MANY_REQUESTS" -> "Terlalu banyak percobaan. Tunggu sebentar lalu coba lagi."
            "ERROR_NETWORK_REQUEST_FAILED" -> "Tidak ada koneksi internet. Periksa jaringan lalu coba lagi."
            else -> e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Gagal terhubung ke layanan Firebase."
        }
    }

    companion object {
        private const val TAG = "FirebaseSyncManager"
        private const val COLLECTION_USERS = "users"
        private const val SUB_TRANSACTIONS = "transactions"
        private const val SUB_BUDGETS = "budgets"
        private const val SUB_TARGETS = "savings_targets"
        private const val SUB_CUSTOM_MENUS = "custom_menu_items"
    }
}
