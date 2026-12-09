package com.bumbuhabang.kossaku.data.model

enum class FinancialStatus(
    val label: String,
    val emoji: String,
    val advice: String
) {
    SULTAN(
        "AMAN",
        "",
        "Keuangan terkendali. Tetap catat pengeluaran dan sisihkan ke target tabungan."
    ),
    WASPADA(
        "WASPADA",
        "",
        "Jatah harian mulai ketat. Kurangi pengeluaran tambahan dan cek menu hemat."
    ),
    DARURAT(
        "DARURAT",
        "",
        "Prioritaskan kebutuhan utama, pilih menu hemat, dan jaga brankas tetap terkunci."
    )
}
