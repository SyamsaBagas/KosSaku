package com.bumbuhabang.kossaku.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

object UserPersonaType {
    const val MAHASISWA_PERANTAU = "MAHASISWA_PERANTAU"
    const val MAHASISWA_PENABUNG = "MAHASISWA_PENABUNG"
    const val PEKERJA_MUDA = "PEKERJA_MUDA"

    fun label(type: String): String = when (type) {
        MAHASISWA_PENABUNG -> "Mahasiswa Penabung"
        PEKERJA_MUDA -> "Pekerja Muda Ngekos"
        else -> "Mahasiswa Perantau"
    }
}

object AuthProviderType {
    const val EMAIL = "EMAIL"
    const val GOOGLE = "GOOGLE"
}

@Entity(
    tableName = "users",
    indices = [Index(value = ["email"], unique = true)]
)
data class UserAccount(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val name: String,
    val email: String,
    val passwordHash: String = "",
    val userType: String = UserPersonaType.MAHASISWA_PERANTAU,
    val authProvider: String = AuthProviderType.EMAIL,
    val campusOrNote: String = "",
    val photoPath: String? = null,
    val firebaseUid: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
