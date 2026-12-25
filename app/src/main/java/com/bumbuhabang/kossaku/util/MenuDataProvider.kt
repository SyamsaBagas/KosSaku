package com.bumbuhabang.kossaku.util

import com.bumbuhabang.kossaku.data.model.MenuItem

object MenuDataProvider {

    fun getAllMenus(): List<MenuItem> = listOf(
        // Sarapan
        MenuItem(
            "Nasi Uduk",
            8000.0,
            "sarapan",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/95/Nasi_Uduk_Betawi.jpg/500px-Nasi_Uduk_Betawi.jpg"
        ),
        MenuItem(
            "Lontong Sayur",
            10000.0,
            "sarapan",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/ee/Lontong_Sayur_emping.jpg/500px-Lontong_Sayur_emping.jpg"
        ),
        MenuItem(
            "Bubur Ayam",
            10000.0,
            "sarapan",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a8/Bubur_ayam_chicken_porridge.JPG/500px-Bubur_ayam_chicken_porridge.JPG"
        ),
        MenuItem(
            "Roti + Teh Hangat",
            7000.0,
            "sarapan",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b3/Roti_Bakar_Aik_Seng.jpg/500px-Roti_Bakar_Aik_Seng.jpg"
        ),
        MenuItem(
            "Nasi Kuning",
            8000.0,
            "sarapan",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/0a/Nasi_Kuning_Daun_Pisang.jpg/500px-Nasi_Kuning_Daun_Pisang.jpg"
        ),
        MenuItem(
            "Gorengan + Kopi Sachet",
            5000.0,
            "sarapan",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/21/Mendoan_dan_Kopi_Tubruk.jpg/500px-Mendoan_dan_Kopi_Tubruk.jpg"
        ),
        MenuItem(
            "Indomie Rebus",
            5000.0,
            "sarapan",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/fd/Indomie_Kuah_Soto_Mie_%28dgn_telur%29.png/500px-Indomie_Kuah_Soto_Mie_%28dgn_telur%29.png"
        ),
        MenuItem(
            "Nasi + Telur Ceplok",
            7000.0,
            "sarapan",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/35/Nasi_telur_Pontianak.jpg/500px-Nasi_telur_Pontianak.jpg"
        ),

        // Makan Siang
        MenuItem(
            "Nasi Warteg Komplit",
            14000.0,
            "makan_siang",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7f/Nasi_Campur_dengan_Lauk_beraneka_Ragam.jpg/500px-Nasi_Campur_dengan_Lauk_beraneka_Ragam.jpg"
        ),
        MenuItem(
            "Nasi Goreng",
            13000.0,
            "makan_siang",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/08/Nasi_goreng_2.jpg/500px-Nasi_goreng_2.jpg"
        ),
        MenuItem(
            "Ayam Geprek",
            15000.0,
            "makan_siang",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8e/Ayam_geprek_dan_lalapan.jpg/500px-Ayam_geprek_dan_lalapan.jpg"
        ),
        MenuItem(
            "Mie Ayam",
            12000.0,
            "makan_siang",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/82/Mi_ayam_jamur.JPG/500px-Mi_ayam_jamur.JPG"
        ),
        MenuItem(
            "Bakso",
            12000.0,
            "makan_siang",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/5/55/Bakso_khas_Solo.jpg/500px-Bakso_khas_Solo.jpg"
        ),
        MenuItem(
            "Nasi + Tempe Orek",
            7000.0,
            "makan_siang",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/18/Orak-arik_tempe.JPG/500px-Orak-arik_tempe.JPG"
        ),
        MenuItem(
            "Nasi + Telur Balado",
            8000.0,
            "makan_siang",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/1c/Nasi_uduk_telur_balado_Jkt_11_Juli_18.jpg/500px-Nasi_uduk_telur_balado_Jkt_11_Juli_18.jpg"
        ),
        MenuItem(
            "Indomie + Telur",
            8000.0,
            "makan_siang",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/60/Indomie_and_egg.jpg/500px-Indomie_and_egg.jpg"
        ),

        // Makan Malam
        MenuItem(
            "Nasi Padang",
            16000.0,
            "makan_malam",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4a/Nasi_Padang_Enak_Sedap.jpg/500px-Nasi_Padang_Enak_Sedap.jpg"
        ),
        MenuItem(
            "Soto Ayam",
            12000.0,
            "makan_malam",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/69/Soto_Ayam_home-made.JPG/500px-Soto_Ayam_home-made.JPG"
        ),
        MenuItem(
            "Pecel Lele",
            14000.0,
            "makan_malam",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/31/Nasi_Uduk_Pecel_Lele.jpg/500px-Nasi_Uduk_Pecel_Lele.jpg"
        ),
        MenuItem(
            "Nasi Kucing Angkringan",
            5000.0,
            "makan_malam",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/9d/Nasi_kucing_langgi.jpg/500px-Nasi_kucing_langgi.jpg"
        ),
        MenuItem(
            "Nasi + Tahu Tempe",
            7000.0,
            "makan_malam",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/ce/Tahu_dan_Tempe_Goreng.jpg/500px-Tahu_dan_Tempe_Goreng.jpg"
        ),
        MenuItem(
            "Indomie Goreng",
            5000.0,
            "makan_malam",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4e/Indomie_Mi_goreng_%2803-07-2021%29.jpg/500px-Indomie_Mi_goreng_%2803-07-2021%29.jpg"
        ),

        // Snack
        MenuItem(
            "Es Teh Manis",
            3000.0,
            "snack",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/64/Es_teh_manis.jpg/500px-Es_teh_manis.jpg"
        ),
        MenuItem(
            "Gorengan (5 pcs)",
            5000.0,
            "snack",
            "",
            false,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/28/Gorengan_sebagai_lauk.jpg/500px-Gorengan_sebagai_lauk.jpg"
        ),
        MenuItem(
            "Pop Mie",
            5000.0,
            "snack",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/dc/Cup_of_instant_noodles.jpg/500px-Cup_of_instant_noodles.jpg"
        ),
        MenuItem(
            "Roti Tawar + Selai",
            4000.0,
            "snack",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f7/Jam_Toast_%283370086670%29.jpg/500px-Jam_Toast_%283370086670%29.jpg"
        ),
        MenuItem(
            "Kopi Sachet",
            2000.0,
            "snack",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/ca/Olahan_kopi_khas_jember_sachet_instan_1.jpg/500px-Olahan_kopi_khas_jember_sachet_instan_1.jpg"
        ),
        MenuItem(
            "Biskuit Saku",
            3000.0,
            "snack",
            "",
            true,
            "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/91/Biskuit_Marie_Regal.jpg/500px-Biskuit_Marie_Regal.jpg"
        )
    )

    fun getCategories(): List<String> = listOf(
        "semua",
        "tanggal_tua",
        "sarapan",
        "makan_siang",
        "makan_malam",
        "snack"
    )

    fun getCategoryLabel(category: String): String = when (category) {
        "semua" -> "Semua"
        "tanggal_tua" -> "Tanggal Tua"
        "sarapan" -> "Sarapan"
        "makan_siang" -> "Makan Siang"
        "makan_malam" -> "Makan Malam"
        "snack" -> "Snack"
        else -> category
    }

    fun filterMenus(
        category: String,
        maxBudget: Double,
        affordableOnly: Boolean,
        customMenus: List<MenuItem> = emptyList(),
        searchQuery: String = "",
        hasBudgetConfigured: Boolean = maxBudget > 0.0
    ): List<MenuItem> {
        val combined = customMenus + getAllMenus()
        val byCategory = when (category) {
            "semua" -> combined
            "tanggal_tua" -> combined.filter { it.isTanggalTua }
            else -> combined.filter { it.category == category }
        }
        val query = searchQuery.trim()
        val byQuery = if (query.isBlank()) {
            byCategory
        } else {
            byCategory.filter {
                it.name.contains(query, ignoreCase = true) ||
                    getCategoryLabel(it.category).contains(query, ignoreCase = true)
            }
        }
        return if (affordableOnly && hasBudgetConfigured) {
            byQuery.filter { it.price <= maxBudget }.sortedBy { it.price }
        } else {
            byQuery.sortedBy { it.price }
        }
    }
}
