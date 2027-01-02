package com.bumbuhabang.kossaku.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "custom_menu_items")
data class CustomMenuItem(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val userId: Long = 1L,
    val name: String,
    val price: Double,
    val category: String,       // "sarapan", "makan_siang", "makan_malam", "snack"
    val isTanggalTua: Boolean = false,
    val imageUrl: String = "",
    val contentType: String = MenuContentType.REKOMENDASI,
    val ingredients: String = "",
    val recipeSteps: String = "",
    val recommendationNote: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val remoteId: String = ""
) {
    fun toMenuItem(): MenuItem {
        val resolvedType = when {
            (ingredients.isNotBlank() || recipeSteps.isNotBlank()) && recommendationNote.isNotBlank() ->
                MenuContentType.KEDUANYA
            ingredients.isNotBlank() || recipeSteps.isNotBlank() ->
                MenuContentType.RESEP
            recommendationNote.isNotBlank() ->
                MenuContentType.REKOMENDASI
            else -> contentType
        }
        return MenuItem(
            name = name,
            price = price,
            category = category,
            emoji = "",
            isTanggalTua = isTanggalTua,
            imageUrl = imageUrl,
            customId = id,
            contentType = resolvedType,
            ingredients = ingredients,
            recipeSteps = recipeSteps,
            recommendationNote = recommendationNote
        )
    }
}
