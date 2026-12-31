package com.bumbuhabang.kossaku.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val userId: Long = 1L,
    val amount: Double,
    val category: String,
    val description: String,
    val imagePath: String? = null,
    val date: Long = System.currentTimeMillis(),
    val isExpense: Boolean = true,
    val remoteId: String = ""
)
