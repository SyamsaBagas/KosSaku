package com.bumbuhabang.kossaku.util

import com.bumbuhabang.kossaku.data.model.MenuContentType
import com.bumbuhabang.kossaku.data.model.MenuItem

object MenuDataProvider {

    const val TAB_SEMUA = "semua"
    const val TAB_TERMURAH = "termurah"
    const val TAB_TANGGAL_TUA = "tanggal_tua"
    const val TAB_MENU_SAYA = "menu_saya"

    const val PRICE_ALL = "all"
    const val PRICE_UNDER_5K = "under_5k"
    const val PRICE_UNDER_10K = "under_10k"
    const val PRICE_UNDER_15K = "under_15k"

    const val TYPE_ALL = "all"
    const val TYPE_RESEP = "resep"
    const val TYPE_REKOMENDASI = "rekomendasi"

    fun getAllMenus(): List<MenuItem> = listOf(
        // ==================== SARAPAN ====================
        MenuItem(
            name = "Nasi Uduk",
            price = 8000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/95/Nasi_Uduk_Betawi.jpg/500px-Nasi_Uduk_Betawi.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 cup beras cuci bersih\n1 sachet santan instan (65 ml)\n1 lembar daun salam & 1 batang serai geprek\n1/2 sdt garam\nTopping: telur dadar iris, orek tempe, bawang goreng",
            recipeSteps = "Masukkan beras ke rice cooker lalu tuang air seperti biasa.\nTambahkan santan instan, daun salam, serai, dan garam, aduk rata.\nNyalakan mode Cook hingga matang, aduk nasi saat tombol pindah ke Warm.\nSajikan dengan telur dadar atau kerupuk biar makin gurih.",
            recommendationNote = "Beli di gerobak sarapan sekitar kos pukul 06.00–08.00 supaya lauk masih lengkap. Pilih lauk telur dadar + bihun + orek tempe (biasanya Rp 8.000), hindari tambah ayam biar tetap hemat."
        ),
        MenuItem(
            name = "Lontong Sayur",
            price = 10000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/e/ee/Lontong_Sayur_emping.jpg/500px-Lontong_Sayur_emping.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 potong lontong siap makan\n100 gr labu siam potong korek\n1 sachet santan instan & 250 ml air\n2 siung bawang merah, 1 bawang putih, 1 sdt bubuk kari/balado\nKerupuk & telur rebus (opsional)",
            recipeSteps = "Tumis bawang merah dan bawang putih hingga harum di panci kos.\nMasukkan labu siam, air, dan bumbu, masak sampai labu empuk.\nTuang santan instan sambil diaduk pelan, bumbui garam & gula.\nSiram kuah panas ke potongan lontong dan taburi kerupuk.",
            recommendationNote = "Cari pedagang lontong sayur pagi di dekat pasar atau gerbang kampus. Minta kuah labu + tahu saja tanpa rendang untuk menghemat Rp 5.000–7.000 per porsi."
        ),
        MenuItem(
            name = "Bubur Ayam",
            price = 10000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/a/a8/Bubur_ayam_chicken_porridge.JPG/500px-Bubur_ayam_chicken_porridge.JPG",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 porsi nasi putih sisa semalam\n400 ml air atau kaldu ayam bubuk\n1 sdt kaldu bubuk & sejumput garam\nTopping: suwiran ayam/telur rebus, kecap manis, kerupuk, daun bawang",
            recipeSteps = "Masukkan nasi dan air ke panci atau rice cooker (perbandingan 1:4).\nMasak sambil sesekali diaduk hingga nasi hancur dan mengental jadi bubur.\nTambahkan kaldu bubuk dan garam, koreksi rasa.\nSajikan hangat dengan kecap manis, sambal, dan kerupuk.",
            recommendationNote = "Kalau belum terlalu lapar, banyak abang bubur melayani porsi setengah sekitar Rp 6.000–7.000. Lewati sate usus/ati ampela karena satu tusuknya biasanya Rp 3.000–4.000."
        ),
        MenuItem(
            name = "Roti + Teh Hangat",
            price = 7000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/b/b3/Roti_Bakar_Aik_Seng.jpg/500px-Roti_Bakar_Aik_Seng.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "2 lembar roti tawar\n1 sdm margarin & 1 sdm meses/selai/susu kental manis\n1 kantong teh celup\n1 sdt gula pasir & 200 ml air panas",
            recipeSteps = "Oles kedua sisi roti tawar dengan margarin, beri isian meses atau selai.\nPanggang di teflon api kecil 2 menit per sisi hingga keemasan.\nSeduh teh celup dengan air panas dan tambahkan gula secukupnya.\nNikmati selagi hangat sebelum berangkat kuliah.",
            recommendationNote = "Beli 1 bungkus roti tawar isi 10 lembar (~Rp 14.000) di minimarket untuk stok 5 hari sarapan—biaya per pagi cuma sekitar Rp 3.500 sudah termasuk teh celup!"
        ),
        MenuItem(
            name = "Nasi Kuning",
            price = 8000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/0a/Nasi_Kuning_Daun_Pisang.jpg/500px-Nasi_Kuning_Daun_Pisang.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 cup beras cuci bersih\n1/2 sdt kunyit bubuk & 1 sachet santan kecil\n1 lembar daun salam, 1/2 sdt garam\nLauk pelengkap: telur iris, orek tempe, timun",
            recipeSteps = "Campur beras, air, kunyit bubuk, santan, daun salam, dan garam di rice cooker.\nAduk merata agar warna kuning tidak menggumpal.\nMasak seperti nasi biasa hingga matang sempurna.\nSajikan dengan telur dadar iris, sambal, dan irisan timun.",
            recommendationNote = "Warung nasi kuning bungkus daun pisang biasanya jauh lebih murah (Rp 7.000–8.000) daripada pesan online. Ambil paket lauk telur/tempe biar tetap ramah kantong."
        ),
        MenuItem(
            name = "Gorengan + Kopi Sachet",
            price = 5000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/21/Mendoan_dan_Kopi_Tubruk.jpg/500px-Mendoan_dan_Kopi_Tubruk.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "3 pcs gorengan (tempe mendoan / bakwan / tahu isi)\n1 sachet kopi instan favorit\n180 ml air panas",
            recipeSteps = "Seduh kopi sachet di gelas dengan air mendidih lalu aduk rata.\nSajikan bersama gorengan hangat dan cabai rawit.\nTips: tambahkan segelas air putih supaya tetap terhidrasi.",
            recommendationNote = "Pilih tempe goreng atau tahu isi karena lebih tinggi protein daripada pisang goreng/bakwan. Beli kopi sachet rentengan di warung kelontong (~Rp 1.500/sachet) jauh lebih hemat daripada warkop."
        ),
        MenuItem(
            name = "Indomie Rebus",
            price = 5000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/fd/Indomie_Kuah_Soto_Mie_%28dgn_telur%29.png/500px-Indomie_Kuah_Soto_Mie_%28dgn_telur%29.png",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 bungkus mie instan kuah (Soto / Ayam Bawang)\n1 genggam sawi hijau / kol iris (opsional)\n1 butir telur (opsional, +Rp 2.500)\n350 ml air",
            recipeSteps = "Didihkan air di panci elektrik/kompor, masukkan mie dan potongan sayur.\nMasak 2 menit, pecahkan telur jika ada lalu kecilkan api agar tidak hancur.\nTuang bumbu di mangkuk, masukkan mie beserta kuah panasnya.\nAduk rata dan tambahkan cabai rawit iris biar lebih segar.",
            recommendationNote = "Stok mie instan 5 bungkus saat promo minimarket (~Rp 3.100/bungkus). Tambahkan sawi Rp 2.000 seikat yang cukup untuk 3–4 kali masak agar tetap ada serat!"
        ),
        MenuItem(
            name = "Nasi + Telur Ceplok",
            price = 7000.0,
            category = "sarapan",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/35/Nasi_telur_Pontianak.jpg/500px-Nasi_telur_Pontianak.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 porsi nasi putih hangat\n1 butir telur ayam\n1 siung bawang putih cincang\n1 sdm kecap manis + 1 sdt kecap asin\n1 sdm minyak goreng",
            recipeSteps = "Panaskan minyak, tumis bawang putih cincang sampai wangi dan agak garing.\nCeplok telur di atas bawang putih, goreng hingga pinggirannya renyah.\nTuang campuran kecap manis dan kecap asin di pinggir wajan hingga mendesis.\nAngkat dan sajikan langsung di atas nasi hangat.",
            recommendationNote = "Beli telur per 1/4 kg (~4 butir, Rp 7.500) di warung dekat kos dan masak nasi sendiri di rice cooker—satu porsi Nasi Telur Pontianak cuma butuh modal sekitar Rp 4.000!"
        ),

        // ==================== MAKAN SIANG ====================
        MenuItem(
            name = "Nasi Warteg Komplit",
            price = 14000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/7/7f/Nasi_Campur_dengan_Lauk_beraneka_Ragam.jpg/500px-Nasi_Campur_dengan_Lauk_beraneka_Ragam.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "1 porsi nasi putih\n1 lauk utama (telur balado / tongkol / ayam suwir)\n1 sayur (tumis kangkung / sayur sop / capcay)\n1 lauk pendamping (orek tempe / tahu goreng)",
            recipeSteps = "Pesan kombinasi 1 protein + 1 sayur + 1 orek tempe agar gizi tetap lengkap.\nMinta kuah sayur atau kuah rendang tipis supaya nasi tidak kering.\nBungkus jika ingin porsi nasi lebih banyak untuk dibagi dua kali makan.",
            recommendationNote = "Trik warteg anak kos: minta 'dibungkus' karena porsi nasi bungkus biasanya 1,3x lebih banyak daripada makan di tempat! Pilih kombinasi telur + orek tempe + tumis sayur biasanya hanya Rp 10.000–12.000."
        ),
        MenuItem(
            name = "Nasi Goreng",
            price = 13000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/0/08/Nasi_goreng_2.jpg/500px-Nasi_goreng_2.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 piring nasi dingin (nasi semalam lebih enak)\n1 butir telur ayam\n2 siung bawang merah & 1 bawang putih iris\n1 sdm kecap manis, 1/2 sdt saus tiram, garam & merica\n3 buah cabai rawit (sesuai selera)",
            recipeSteps = "Panaskan sedikit minyak, buat telur orak-arik lalu sisihkan ke pinggir wajan.\nTumis bawang merah, bawang putih, dan cabai sampai harum.\nMasukkan nasi dingin, aduk cepat dengan api agak besar.\nTambahkan kecap manis, saus tiram, garam, dan merica, aduk hingga berasap wangi.",
            recommendationNote = "Manfaatkan nasi sisa semalam di rice cooker + 1 telur untuk bikin nasi goreng rumahan modal Rp 6.000. Kalau beli di gerobak, pilih nasi goreng biasa tanpa ekstra sosis/bakso."
        ),
        MenuItem(
            name = "Ayam Geprek",
            price = 15000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/8e/Ayam_geprek_dan_lalapan.jpg/500px-Ayam_geprek_dan_lalapan.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 potong ayam goreng krispi (atau tempe/tahu goreng tepung)\n5–8 cabai rawit merah & 2 siung bawang putih\n1/4 sdt garam & sejumput kaldu bubuk\n2 sdm minyak panas bekas menggoreng\nNasi putih & lalapan timun",
            recipeSteps = "Ulek kasar cabai rawit, bawang putih, garam, dan kaldu bubuk.\nSiram ulekan sambal dengan 2 sdm minyak panas agar bau langu hilang.\nLetakkan ayam goreng krispi di atas sambal lalu geprek hingga meresap.\nSajikan dengan nasi hangat dan irisan timun.",
            recommendationNote = "Cari gerai geprek kampus yang menyediakan 'ambil nasi & es teh sepuasnya' di kisaran Rp 12.000–15.000. Mau versi super hemat? Ganti ayam jadi Tempe Geprek modal cuma Rp 6.000!"
        ),
        MenuItem(
            name = "Mie Ayam",
            price = 12000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/8/82/Mi_ayam_jamur.JPG/500px-Mi_ayam_jamur.JPG",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 bungkus mie telur kering\n1 genggam sawi hijau\n1 sdm kecap manis, 1 sdt kecap asin, 1 sdm minyak bawang\nTopping: ayam kecap / telur rebus & daun bawang",
            recipeSteps = "Rebus mie telur dan sawi hijau hingga empuk, lalu tiriskan.\nSiapkan mangkuk berisi minyak bawang, kecap asin, dan sedikit lada.\nMasukkan mie panas ke mangkuk lalu aduk rata hingga mengkilap.\nTambahkan topping ayam kecap atau telur rebus, sajikan dengan kuah kaldu hangat.",
            recommendationNote = "Beli mie ayam gerobak tanpa bakso/ceker biasanya hanya Rp 10.000–12.000 dan sudah bikin kenyang sampai sore. Minum air putih/teh tawar biar tidak nambah Rp 4.000."
        ),
        MenuItem(
            name = "Bakso",
            price = 12000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/5/55/Bakso_khas_Solo.jpg/500px-Bakso_khas_Solo.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "5 butir bakso sapi siap masak\n1/2 keping bihun atau mie kuning\n1 genggam sawi hijau & seledri\n1 siung bawang putih geprek, 1/2 sdt kaldu sapi, lada",
            recipeSteps = "Didihkan 400 ml air bersama bawang putih geprek, kaldu sapi, dan lada.\nMasukkan bakso, masak 5 menit hingga mengapung.\nMasukkan bihun dan sawi hijau, rebus sebentar 2 menit.\nTuang ke mangkuk, beri bawang goreng, seledri, sambal, dan kecap.",
            recommendationNote = "Pesan bakso kuah campur bihun & mie (minta tambahan lontong Rp 2.000 jika butuh lebih kenyang) dibanding pesan bakso urat/beranak yang bisa tembus Rp 20.000+."
        ),
        MenuItem(
            name = "Nasi + Tempe Orek",
            price = 7000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/18/Orak-arik_tempe.JPG/500px-Orak-arik_tempe.JPG",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1/2 papan tempe potong dadu kecil\n2 siung bawang merah, 1 bawang putih, 3 cabai merah iris\n2 sdm kecap manis, 1/2 sdt gula merah/pasir, garam\n1 lembar daun salam & sedikit air",
            recipeSteps = "Goreng tempe setengah kering lalu angkat dan tiriskan.\nTumis bawang merah, bawang putih, cabai, dan daun salam hingga harum.\nMasukkan tempe, kecap manis, sedikit air, dan garam.\nMasak sampai bumbu meresap dan agak kering. Sajikan dengan nasi hangat.",
            recommendationNote = "Masak 1 papan tempe penuh (~Rp 4.000) jadi orek tempe kering—bisa disimpan di wadah tertutup untuk stok lauk 3–4 kali makan! Tinggi protein nabati dan super hemat."
        ),
        MenuItem(
            name = "Nasi + Telur Balado",
            price = 8000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/1/1c/Nasi_uduk_telur_balado_Jkt_11_Juli_18.jpg/500px-Nasi_uduk_telur_balado_Jkt_11_Juli_18.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "2 butir telur rebus kupas\n4 cabai merah keriting, 2 bawang merah, 1 bawang putih, 1/2 tomat\n1/2 sdt garam, 1/2 sdt gula, sedikit minyak\nNasi putih hangat",
            recipeSteps = "Goreng sebentar telur rebus hingga kulit luarnya sedikit kecokelatan.\nHaluskan atau cincang kasar cabai, bawang merah, bawang putih, dan tomat.\nTumis bumbu balado sampai matang dan keluar minyak merahnya.\nMasukkan telur, bumbui garam & gula, aduk rata lalu sajikan dengan nasi.",
            recommendationNote = "Di warteg atau rumah makan Padang pinggir jalan, paket Nasi + Telur Balado + kuah gulai + sayur nangka biasanya cuma Rp 8.000–10.000 dan dijamin kenyang!"
        ),
        MenuItem(
            name = "Indomie + Telur",
            price = 8000.0,
            category = "makan_siang",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/60/Indomie_and_egg.jpg/500px-Indomie_and_egg.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 bungkus Indomie (Goreng atau Rebus)\n1 butir telur ayam\n1 genggam sawi hijau / tauge\nCabai rawit iris & bawang goreng",
            recipeSteps = "Rebus mie dan sawi hingga matang sesuai selera.\nGoreng telur mata sapi setengah matang atau rebus bareng mie.\nCampur mie dengan seluruh bumbu sampai merata.\nSajikan dengan telur di atasnya dan taburan bawang goreng.",
            recommendationNote = "Bikin sendiri di kos cuma habis ~Rp 5.500 (mie Rp 3.100 + telur Rp 2.400) dibanding beli di warmindo Rp 9.000–11.000. Tambahkan sedikit sayur biar nutrisinya lebih baik."
        ),

        // ==================== MAKAN MALAM ====================
        MenuItem(
            name = "Nasi Padang",
            price = 16000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4a/Nasi_Padang_Enak_Sedap.jpg/500px-Nasi_Padang_Enak_Sedap.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "1 bungkus Nasi Padang (nasi porsi besar)\nLauk pilihan: telur dadar tebal / ayam bakar / perkedel\nPelengkap gratis: sayur nangka, daun singkong, kuah gulai, sambal ijo",
            recipeSteps = "Pilih lauk telur dadar Padang atau perkedel (Rp 11.000–13.000) atau ayam (Rp 15.000–16.000).\nMinta 'dibungkus' agar dapat porsi nasi ekstra banyak.\nMinta sambal ijo dan kuah rendang/gulai dipisah bila ingin disisakan untuk besok pagi.",
            recommendationNote = "Rahasia klasik anak kos: pesan Nasi Padang BUNGKUS dengan lauk Telur Dadar Padang! Porsinya besar banget—bisa dimakan setengah untuk malam dan sisanya dihangatkan untuk sarapan."
        ),
        MenuItem(
            name = "Soto Ayam",
            price = 12000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/69/Soto_Ayam_home-made.JPG/500px-Soto_Ayam_home-made.JPG",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1/2 bungkus bumbu soto instan\n100 gr dada ayam / 1 butir telur rebus\nSegenggam kol iris, tauge, bihun\n400 ml air, jeruk nipis & sambal\nNasi putih hangat",
            recipeSteps = "Rebus ayam dengan air dan bumbu soto instan selama 12 menit hingga matang.\nAngkat ayam lalu suwir-suwir.\nTata nasi/bihun, kol, tauge, dan suwiran ayam di mangkuk.\nSiram kuah soto panas, tambahkan perasan jeruk nipis dan sambal.",
            recommendationNote = "Di warung soto Lamongan/Kudus, pilih soto campur nasi (Rp 10.000–12.000) dibanding nasi pisah yang biasanya lebih mahal Rp 2.000–3.000."
        ),
        MenuItem(
            name = "Pecel Lele",
            price = 14000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/3/31/Nasi_Uduk_Pecel_Lele.jpg/500px-Nasi_Uduk_Pecel_Lele.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 ekor lele segar bersih + 1/2 sachet bumbu marinasi instan\nSambal: 5 cabai rawit, 2 cabai merah, 1/2 tomat, 1/2 sdt terasi, garam & gula\nLalapan: timun, kol, kemangi\nNasi hangat",
            recipeSteps = "Lumuri lele dengan bumbu marinasi instan selama 10 menit, lalu goreng hingga kering renyah.\nGoreng sebentar bahan sambal (cabai, tomat, terasi) lalu ulek dengan garam dan gula.\nSajikan lele goreng panas bersama nasi, sambal, dan lalapan segar.",
            recommendationNote = "Pecel lele tenda pinggir jalan paling worth it dibanding ayam goreng (selisih Rp 4.000–6.000) dengan gizi protein yang sama tingginya. Tambah tahu/tempe goreng Rp 2.000 kalau masih lapar."
        ),
        MenuItem(
            name = "Nasi Kucing Angkringan",
            price = 5000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/9d/Nasi_kucing_langgi.jpg/500px-Nasi_kucing_langgi.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "1–2 bungkus nasi kucing (sambal teri / oseng tempe / bandeng)\n1 gorengan tempe/tahu bacem\nTeh hangat tawar/manis",
            recipeSteps = "Pilih nasi kucing isi sambal teri atau oseng tempe yang paling mengenyangkan.\nBisa minta dibakar sebentar di arang angkringan biar wangi dan hangat.\nBatasi ambil sate-satean maksimal 1 tusuk supaya total tetap hemat.",
            recommendationNote = "Jebakan angkringan itu di sate-sateannya! Fokus ambil 2 bungkus nasi kucing (Rp 6.000) + 1 gorengan (Rp 1.000) daripada 1 nasi + 4 sate yang diam-diam bisa habis Rp 18.000."
        ),
        MenuItem(
            name = "Nasi + Tahu Tempe",
            price = 7000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/ce/Tahu_dan_Tempe_Goreng.jpg/500px-Tahu_dan_Tempe_Goreng.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "2 potong tahu putih & 3 potong tempe\n1/2 sachet bumbu goreng/marinasi instan\nSambal kecap: 3 cabai rawit iris, 1 bawang merah iris, 2 sdm kecap manis\nNasi putih hangat",
            recipeSteps = "Rendam tahu dan tempe di air bumbu marinasi 5 menit.\nGoreng tahu tempe hingga kuning keemasan lalu tiriskan.\nCampur cabai rawit iris, bawang merah, dan kecap manis di mangkuk kecil.\nSajikan hangat bersama nasi dan sambal kecap pedas manis.",
            recommendationNote = "Penyet tahu tempe di warung pecel lele biasanya cuma Rp 7.000–8.000 sudah dapat nasi, sambal terasi, dan lalapan lengkap. Super hemat tapi tetap sehat!"
        ),
        MenuItem(
            name = "Indomie Goreng",
            price = 5000.0,
            category = "makan_malam",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/4/4e/Indomie_Mi_goreng_%2803-07-2021%29.jpg/500px-Indomie_Mi_goreng_%2803-07-2021%29.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 bungkus Indomie Goreng\n1/2 sdt bawang putih goreng / cabai rawit iris\nOpsional: 1 lembar kol atau sawi hijau\nAir untuk merebus",
            recipeSteps = "Didihkan air, rebus mie selama 2,5–3 menit agar teksturnya tetap kenyal.\nSementara itu, tuang seluruh bumbu ke piring.\nTiriskan mie sampai kering (sisakan 1 sdt air rebusan biar gampang diaduk).\nAduk rata dengan bumbu, taburi bawang goreng dan cabai rawit.",
            recommendationNote = "Biar makin kenyang tanpa nambah banyak biaya, tambahkan irisan timun/kol dan 1 butir telur rebus (+Rp 2.500) daripada makan double mie."
        ),

        // ==================== SNACK ====================
        MenuItem(
            name = "Es Teh Manis",
            price = 3000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/6/64/Es_teh_manis.jpg/500px-Es_teh_manis.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 kantong teh celup\n1,5 sdm gula pasir\n100 ml air panas + 150 ml air dingin & es batu",
            recipeSteps = "Seduh teh celup dengan air panas selama 3 menit hingga pekat.\nMasukkan gula pasir dan aduk sampai larut sempurna.\nTambahkan air dingin dan es batu secukupnya, siap dinikmati.",
            recommendationNote = "Beli es teh jumbo Rp 3.000 di booth pinggir jalan jauh lebih hemat daripada minuman boba/kopi kekinian Rp 20.000+. Bawa tumbler sendiri kalau bikin di kos!"
        ),
        MenuItem(
            name = "Gorengan (5 pcs)",
            price = 5000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = false,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/2/28/Gorengan_sebagai_lauk.jpg/500px-Gorengan_sebagai_lauk.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "5 pcs gorengan campur (tempe, tahu isi, bakwan, pisang goreng)\nCabai rawit hijau secukupnya",
            recipeSteps = "Pilih gorengan yang baru diangkat dari wajan supaya tetap renyah dan tidak terlalu berminyak.\nBisa dibagi 2 untuk camilan sore dan 3 untuk lauk nasi malam.",
            recommendationNote = "Gorengan Rp 5.000 dapat 4–5 potong di gerobak sore. Ambil tempe & tahu isi supaya lebih mengenyangkan daripada camilan kemasan minimarket."
        ),
        MenuItem(
            name = "Pop Mie",
            price = 5000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/d/dc/Cup_of_instant_noodles.jpg/500px-Cup_of_instant_noodles.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 cup mie instan\nAir mendidih secukupnya (sesuai garis batas cup)",
            recipeSteps = "Buka tutup setengahnya, masukkan bumbu dan sayuran kering.\nTuang air mendidih sampai garis batas di dalam cup.\nTutup rapat kembali selama 3–4 menit, lalu aduk rata.",
            recommendationNote = "Beli di warung kelontong atau grosir (Rp 5.000) lebih murah daripada minimarket/kantin (Rp 6.500–8.000). Cocok disimpan 1 cup buat darurat lembur tengah malam."
        ),
        MenuItem(
            name = "Roti Tawar + Selai",
            price = 4000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/f/f7/Jam_Toast_%283370086670%29.jpg/500px-Jam_Toast_%283370086670%29.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "2 lembar roti tawar\n1 sdm selai cokelat / stroberi / kacang\nOpsional: potongan pisang tipis",
            recipeSteps = "Oleskan selai merata di salah satu sisi roti tawar.\nTambahkan irisan pisang jika ada agar makin kenyang dan sehat.\nTangkupkan lembar roti kedua, potong diagonal biar enak dimakan.",
            recommendationNote = "Stok selai pouch kecil (~Rp 10.000) + roti tawar kupas bisa jadi camilan 5–6 kali. Biaya per porsi cuma Rp 3.000–4.000!"
        ),
        MenuItem(
            name = "Kopi Sachet",
            price = 2000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/c/ca/Olahan_kopi_khas_jember_sachet_instan_1.jpg/500px-Olahan_kopi_khas_jember_sachet_instan_1.jpg",
            contentType = MenuContentType.KEDUANYA,
            ingredients = "1 sachet kopi instan (kapal api / good day / nescafe)\n150 ml air panas\nOpsional: es batu & sedikit susu UHT",
            recipeSteps = "Larutkan kopi sachet dengan 50 ml air panas, aduk hingga tidak ada gumpalan.\nTambahkan sisa air panas untuk kopi hangat, atau tuang es batu untuk es kopi kos.\nSiap menemani belajar atau nugas sampai malam.",
            recommendationNote = "Ganti kebiasaan beli es kopi Rp 20.000 jadi kopi sachet + es batu cuma Rp 2.000—dalam seminggu kamu bisa hemat lebih dari Rp 100.000 buat masuk Brankas!"
        ),
        MenuItem(
            name = "Biskuit Saku",
            price = 3000.0,
            category = "snack",
            emoji = "",
            isTanggalTua = true,
            imageUrl = "https://thumb.wikimedia.org/wikipedia/commons/thumb/9/91/Biskuit_Marie_Regal.jpg/500px-Biskuit_Marie_Regal.jpg",
            contentType = MenuContentType.REKOMENDASI,
            ingredients = "1 bungkus kecil biskuit gandum / marie / crackers\nAir mineral atau teh hangat",
            recipeSteps = "Bawa 1 bungkus kecil di tas kuliah untuk jaga-jaga saat jadwal padat.\nCelup ke teh atau susu hangat di kos untuk camilan malam yang nyaman.",
            recommendationNote = "Beli biskuit kemasan besar (Rp 9.000–12.000) lalu bagi ke wadah kecil untuk 4 hari—hampir 2x lebih murah daripada beli kemasan mini satuan."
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

    fun getPriceFilterLabel(priceFilter: String): String = when (priceFilter) {
        PRICE_UNDER_5K -> "≤ Rp 5rb"
        PRICE_UNDER_10K -> "≤ Rp 10rb"
        PRICE_UNDER_15K -> "≤ Rp 15rb"
        else -> "Rentang Harga"
    }

    fun getContentTypeFilterLabel(typeFilter: String): String = when (typeFilter) {
        TYPE_RESEP -> "Ada Resep"
        TYPE_REKOMENDASI -> "Rekomendasi"
        else -> "Tipe Menu"
    }

    fun filterMenus(
        category: String,
        maxBudget: Double,
        affordableOnly: Boolean,
        customMenus: List<MenuItem> = emptyList(),
        searchQuery: String = "",
        hasBudgetConfigured: Boolean = maxBudget > 0.0,
        tabMode: String = TAB_SEMUA,
        priceFilter: String = PRICE_ALL,
        contentTypeFilter: String = TYPE_ALL
    ): List<MenuItem> {
        val combined = customMenus + getAllMenus()

        val byTab = when (tabMode) {
            TAB_TANGGAL_TUA -> combined.filter { it.isTanggalTua }
            TAB_MENU_SAYA -> combined.filter { it.customId != null }
            else -> combined
        }

        val byCategory = when (category) {
            "semua" -> byTab
            "tanggal_tua" -> byTab.filter { it.isTanggalTua }
            else -> byTab.filter { it.category == category }
        }

        val byPriceRange = when (priceFilter) {
            PRICE_UNDER_5K -> byCategory.filter { it.price <= 5000.0 }
            PRICE_UNDER_10K -> byCategory.filter { it.price <= 10000.0 }
            PRICE_UNDER_15K -> byCategory.filter { it.price <= 15000.0 }
            else -> byCategory
        }

        val byType = when (contentTypeFilter) {
            TYPE_RESEP -> byPriceRange.filter {
                it.hasRecipe || it.contentType == MenuContentType.RESEP || it.contentType == MenuContentType.KEDUANYA
            }
            TYPE_REKOMENDASI -> byPriceRange.filter {
                it.hasRecommendation || it.contentType == MenuContentType.REKOMENDASI || it.contentType == MenuContentType.KEDUANYA
            }
            else -> byPriceRange
        }

        val query = searchQuery.trim()
        val byQuery = if (query.isBlank()) {
            byType
        } else {
            byType.filter {
                it.name.contains(query, ignoreCase = true) ||
                    getCategoryLabel(it.category).contains(query, ignoreCase = true) ||
                    it.ingredients.contains(query, ignoreCase = true) ||
                    it.recommendationNote.contains(query, ignoreCase = true)
            }
        }

        val byBudget = if (affordableOnly && hasBudgetConfigured) {
            byQuery.filter { it.price <= maxBudget }
        } else {
            byQuery
        }

        return when (tabMode) {
            TAB_TERMURAH -> byBudget.sortedBy { it.price }
            else -> byBudget.sortedWith(
                compareByDescending<MenuItem> { it.customId != null }
                    .thenBy { it.price }
            )
        }
    }

    /**
     * Menghasilkan rekomendasi menu serupa / ramah kantong untuk ditampilkan di bottom sheet detail.
     */
    fun getRelatedMenus(
        current: MenuItem,
        customMenus: List<MenuItem> = emptyList(),
        maxBudget: Double = 0.0,
        hasBudgetConfigured: Boolean = false,
        limit: Int = 5
    ): List<MenuItem> {
        val pool = (customMenus + getAllMenus()).filter {
            !(it.name == current.name && it.customId == current.customId)
        }
        return pool.sortedWith(
            compareByDescending<MenuItem> { it.category == current.category }
                .thenByDescending { hasBudgetConfigured && it.price <= maxBudget }
                .thenByDescending { it.isTanggalTua == current.isTanggalTua }
                .thenBy { kotlin.math.abs(it.price - current.price) }
        ).take(limit)
    }
}
