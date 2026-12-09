package com.bumbuhabang.kossaku.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

object CycleType {
    const val BULANAN = "BULANAN"
    const val DUA_MINGGUAN = "DUA_MINGGUAN"
    const val MINGGUAN = "MINGGUAN"
    const val CUSTOM = "CUSTOM"

    fun label(type: String, intervalDays: Int = 30): String = when (type) {
        MINGGUAN -> "Mingguan"
        DUA_MINGGUAN -> "2 Mingguan"
        CUSTOM -> "Tiap $intervalDays Hari"
        else -> "Bulanan"
    }

    fun expensePeriodTitle(type: String): String = when (type) {
        MINGGUAN -> "Pengeluaran Minggu Ini"
        DUA_MINGGUAN -> "Pengeluaran 2 Minggu Ini"
        CUSTOM -> "Pengeluaran Siklus Ini"
        else -> "Pengeluaran Bulan Ini"
    }
}

@Entity(tableName = "monthly_budget")
data class MonthlyBudget(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val totalBudget: Double,
    val currentBalance: Double = totalBudget,
    val balanceSetAt: Long = System.currentTimeMillis(),
    val cycleType: String = CycleType.BULANAN,
    val cycleIntervalDays: Int = 30,
    val cycleStartAt: Long = System.currentTimeMillis(),
    val brankasAmount: Double = 0.0,
    val fixedCostAmount: Double = 0.0,
    val isBrankasLocked: Boolean = true,
    val paydayDay: Int = 1,
    val month: Int,
    val year: Int,
    val nextPayday: Long,
    val createdAt: Long = System.currentTimeMillis()
)
