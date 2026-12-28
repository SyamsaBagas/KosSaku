# KosSaku (Bertahan Hidup)

> **"Tahu uangmu cukup untuk berapa hari, dari awal bulan sampai tanggal tua."**

**KosSaku** adalah aplikasi Android pengelola keuangan pribadi yang dirancang khusus sebagai asisten bertahan hidup bagi **mahasiswa perantau** dan **pekerja muda yang ngekos**. Berbeda dari aplikasi pencatat keuangan umum, KosSaku langsung menjawab pertanyaan utama anak kos: *uang pegangan saat ini cukup untuk berapa hari lagi hingga kiriman atau gajian berikutnya?*

Proyek ini dikembangkan untuk mata kuliah **Pengembangan Aplikasi Bergerak (Expo PAB)** — Program Studi Informatika, Fakultas Teknologi Industri, **Universitas Islam Indonesia (UII)**.

---

## Anggota Kelompok Bumbu Habang (Kelas B)

| No | Nama Lengkap | NIM | Peran & Fokus Modul |
| :-: | :--- | :---: | :--- |
| 1 | **Qastalan Nurullah** | 24523101 | Database Room/DAO, Normalisasi Data & Kalkulator Sisa Hari |
| 2 | **Muhammad Yusril Irawan** | 24523118 | Dashboard, Rekap Periode, Pencatatan Transaksi & Lampiran Foto |
| 3 | **Syamsa Bagaskara Putra Sigit** | 245232009 | Katalog Menu Hemat Dinamis & Sistem Notifikasi Pengingat |
| 4 | **Syifana Darwin** | 24523273 | Brankas Akhir Bulan, Target Tabungan Barang & Pengujian (QA) |

---

## Fitur Utama

1. **Autentikasi Akun Pengguna & Masuk dengan Google (Multi-Akun)**
   - Pendaftaran dan masuk menggunakan Email & Kata Sandi terenkripsi (*SHA-256 salted*) maupun **Autentikasi Akun Google**, lengkap dengan pilihan tipe persona anak kos (**Mahasiswa Perantau**, **Mahasiswa Penabung**, **Pekerja Muda**).
   - Data anggaran, transaksi, brankas, dan target setiap akun tersimpan terpisah secara aman serta mendukung **Logout / Ganti Akun**.

2. **Kalkulator Sisa Hari & Alokasi Jatah Harian Otomatis**
   - Mendukung siklus kiriman fleksibel (**Bulanan**, **2 Mingguan**, **Mingguan**, maupun **Custom N Hari**) dan pengaturan saldo awal/tengah siklus.
   - Menghitung **Sisa Jatah Hari Ini**, **Jatah Harian**, **Sisa Uang Saku**, serta indikator status keuangan real-time (**Aman/Sultan**, **Waspada**, **Darurat**).
   - Menawarkan opsi pengelolaan **sisa jatah kemarin** (*carry-over* ke hari ini, bagi rata ke sisa hari, simpan ke Brankas, atau tabung ke Target).

3. **Pencatatan Pengeluaran, Pemasukan Sampingan & Foto Struk/Barang**
   - Catat pengeluaran maupun pemasukan tambahan (Kiriman, Freelance, Bonus, Beasiswa) lengkap dengan pratinjau kenaikan jatah harian secara langsung.
   - Pilihan tanggal transaksi fleksibel (**Hari ini**, **Kemarin**, atau **Pilih Tanggal**) serta lampiran foto barang/struk dari kamera maupun galeri yang dikompresi otomatis secara lokal.

4. **Insight Visual & Rekap Periode (Harian, Mingguan, Bulanan)**
   - **Tab Insight**: Grafik batang tren pengeluaran **7 hari terakhir** dan grafik **Donut komposisi kategori**.
   - **Tab Riwayat**: Pencarian, filter kategori, filter periode waktu (**Semua Waktu**, **Hari Ini**, **Minggu Ini**, **Siklus/Bulan Ini**) lengkap dengan ringkasan total rupiah serta fitur **Bagikan Ringkasan Teks & Ekspor CSV (Excel/Sheets)**.

5. **Rekomendasi Menu Hemat Dinamis**
   - Katalog menu ramah kantong anak kos (Sarapan, Makan Siang, Makan Malam, Snack, dan **Tanggal Tua**) yang tersinkron langsung dengan **sisa jatah hari ini**, dilengkapi label **`Muat jatah`** / **`Lewat jatah`**, tombol **`+ Catat`** 1-ketuk, dan penambahan menu *custom*.

6. **Brankas Akhir Bulan (Pencairan Darurat) & Target Barang Impian**
   - **Brankas**: Mengunci dana cadangan dan biaya tetap (kos, listrik, kuota) agar tidak ikut terpakai belanja harian, lengkap dengan fitur **Pakai Dana Brankas** otomatis saat uang saku habis/kurang maupun tombol pencairan darurat ke Saku Utama.
   - **Target Tabungan**: Memantau progres tabungan barang impian (tambah/edit target, tabung sisa jatah harian, atau pindahkan saldo Brankas ke Target).

7. **Pengalaman Pengguna Modern & 100% Offline-First**
   - Penyimpanan lokal penuh menggunakan **Room (SQLite)** — tetap berjalan cepat meski sedang kehabisan kuota internet di tanggal tua.
   - Antarmuka Material 3 dengan komponen *Liquid Glass*, animasi mikro responsif, dukungan penuh **Mode Gelap (Dark Mode)** dan **Orientasi Landscape**, **Panduan Awal 3 Langkah** untuk pengguna baru, serta **Mode Simulasi Data Expo (7 Hari)** & **Reset Data** di menu Pengaturan.

---

## Arsitektur & Teknologi

- **Bahasa & Platform**: Kotlin, Android SDK (Min SDK 24 / Target SDK 34)
- **Arsitektur**: MVVM (*Model–View–ViewModel*) + Repository Pattern + *Single-Activity Jetpack Navigation*
- **Database Lokal**: AndroidX Room (`SQLite`, Offline-First)
- **UI & Animasi**: ViewBinding, Material Components 3, Custom Canvas Views (`LiquidGlassNavBar`, `LiquidGlassSegmentedControl`, `DailyExpenseBarChartView`, `DonutChartView`), `UiMotion`
- **Background & Media**: AndroidX WorkManager (Pengingat Harian), Coil (Pemuatan Gambar), Exif-aware Image Compression

---

## Cara Menjalankan Proyek

1. Buka folder proyek ini menggunakan **Android Studio** (JDK 17 / JBR bawaan Android Studio).
2. Tunggu proses *Gradle Sync* selesai, lalu tekan tombol **Run (`▶`)** ke emulator atau perangkat Android fisik.
3. Atau jalankan *build* dan *unit test* melalui terminal:
   ```powershell
   .\gradlew.bat assembleDebug testDebugUnitTest
   ```
4. **Tips Demo / Expo**: Buka aplikasi → ketuk **Profil / Ikon Pengaturan** di kanan atas → pilih **"Isi Data Simulasi Expo (7 Hari)"** untuk langsung melihat contoh grafik 7 hari, donat kategori, brankas, dan target yang terisi penuh, atau pilih **"Reset Data Saku"** untuk mendemokan alur pengguna baru dari `Rp 0`.
