package com.bumbuhabang.kossaku.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "savings_targets")
data class SavingsTarget(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val userId: Long = 1L,
    val name: String,
    val targetAmount: Double,
    val savedAmount: Double = 0.0,
    val iconEmoji: String = "Elektronik",
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val remoteId: String = ""
)
