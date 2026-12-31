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
    val userId: Long = 1L,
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
    val createdAt: Long = System.currentTimeMillis(),
    /** Tambahan jatah (sisa hari sebelumnya) yang hanya berlaku untuk hari [carryOverDate]. */
    val carryOverAmount: Double = 0.0,
    /** Awal hari (start of day millis) tempat [carryOverAmount] berlaku. */
    val carryOverDate: Long = 0L,
    /** Awal hari terakhir di mana sisa jatah hari sebelumnya sudah diputuskan pengguna. */
    val leftoverCheckedDay: Long = 0L,
    val remoteId: String = ""
)

/** Pilihan pengguna untuk sisa jatah harian kemarin. */
enum class LeftoverChoice {
    /** Seluruh sisa ditambahkan ke jatah hari berikutnya (hari ini). */
    CARRY_TO_NEXT_DAY,
    /** Sisa dibagi rata ke seluruh hari yang tersisa sampai kiriman berikutnya. */
    SPREAD_EVENLY,
    /** Sisa dimasukkan ke brankas (tabungan terkunci). */
    TO_BRANKAS,
    /** Sisa ditabung ke target barang impian. */
    TO_TARGET
}
