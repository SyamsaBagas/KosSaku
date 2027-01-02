package com.bumbuhabang.kossaku.data.model

object MenuContentType {
    const val RESEP = "resep"             // Masak sendiri
    const val REKOMENDASI = "rekomendasi" // Beli warung / rekomendasi tempat
    const val KEDUANYA = "keduanya"       // Bisa masak sendiri & ada rekomendasi beli

    fun label(type: String): String = when (type) {
        RESEP -> "Resep"
        REKOMENDASI -> "Rekomendasi"
        else -> "Resep & Tips"
    }
}

data class MenuItem(
    val name: String,
    val price: Double,
    val category: String,       // "sarapan", "makan_siang", "makan_malam", "snack"
    val emoji: String = "",
    val isTanggalTua: Boolean = false,  // true = menu tanggal tua (very cheap)
    val imageUrl: String = "",
    val customId: Long? = null, // non-null if created by user
    val contentType: String = MenuContentType.KEDUANYA,
    val ingredients: String = "",
    val recipeSteps: String = "",
    val recommendationNote: String = ""
) {
    val hasRecipe: Boolean
        get() = ingredients.isNotBlank() || recipeSteps.isNotBlank()

    val hasRecommendation: Boolean
        get() = recommendationNote.isNotBlank()
}
