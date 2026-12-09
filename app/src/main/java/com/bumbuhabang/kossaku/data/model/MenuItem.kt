package com.bumbuhabang.kossaku.data.model

data class MenuItem(
    val name: String,
    val price: Double,
    val category: String,       // "sarapan", "makan_siang", "makan_malam", "snack"
    val emoji: String,
    val isTanggalTua: Boolean,  // true = menu tanggal tua (very cheap)
    val imageUrl: String = "",
    val customId: Long? = null  // non-null if created by user
)
