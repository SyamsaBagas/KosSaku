# Panduan Setup Firebase untuk KosSaku (Hybrid: Room + Firebase Auth + Cloud Firestore)

Kode integrasi Firebase sudah terpasang di proyek ini dengan arsitektur **Hybrid Offline-First**:
- **Mode Tamu (belum login):** seluruh data tersimpan lokal di Room (SQLite) dan bisa dipakai 100% offline.
- **Mode Akun (sudah login):** autentikasi lewat **Firebase Authentication** (Email/Password & Google Sign-In), data tetap disimpan instan di Room lokal sekaligus disinkronkan ke **Cloud Firestore** di bawah `users/{uid}/...`.
- **Migrasi otomatis:** data yang dicatat saat Mode Tamu akan otomatis ikut dipindahkan ke akun dan diunggah ke Firestore saat pengguna pertama kali mendaftar / masuk akun baru.
- **Aman sebelum setup:** `app/build.gradle.kts` otomatis mengaktifkan plugin `com.google.gms.google-services` hanya saat `app/google-services.json` sudah ada, sehingga aplikasi tetap bisa di-build sebelum file tersebut dipasang.

---

## Langkah 1 — Buat Project di Firebase Console
1. Buka [Firebase Console](https://console.firebase.google.com/) dan login dengan akun Google Anda.
2. Klik **Add project** / **Create a project**, beri nama `KosSaku` (atau nama lain sesuai kebutuhan).
3. Google Analytics opsional (boleh dimatikan agar setup lebih cepat), lalu klik **Create project**.

---

## Langkah 2 — Daftarkan Aplikasi Android (`com.bumbuhabang.kossaku`)
1. Di halaman utama project Firebase, klik ikon **Android** untuk menambahkan aplikasi Android.
2. Isi form pendaftaran:
   - **Android package name:** `com.bumbuhabang.kossaku` *(harus sama persis dengan `applicationId` di `app/build.gradle.kts`)*
   - **App nickname (opsional):** `KosSaku Android`
   - **Debug signing certificate SHA-1** *(wajib untuk Google Sign-In)*:
     Jalankan perintah berikut di terminal proyek (PowerShell) untuk melihat SHA-1 debug Anda:
     ```powershell
     .\gradlew.bat signingReport "-Dorg.gradle.java.home=C:\Program Files\Android\Android Studio\jbr"
     ```
     Salin nilai **SHA1** dari varian `Variant: debug` lalu tempel di Firebase Console.
3. Klik **Register app**.

---

## Langkah 3 — Pasang `google-services.json`
1. Klik **Download google-services.json**.
2. Letakkan file tersebut tepat di dalam folder `app/`:
   ```
   KosSaku/
   └── app/
       ├── build.gradle.kts
       └── google-services.json   <-- taruh di sini
   ```
3. *(Opsional jika repo GitHub bersifat publik)* Tambahkan `app/google-services.json` ke `.gitignore` jika tidak ingin konfigurasi Firebase ikut ter-push ke publik. Jika tim butuh file yang sama di repo privat, boleh dibagikan lewat chat tim atau repo privat.
4. Lakukan **Sync Project with Gradle Files** di Android Studio — plugin `com.google.gms.google-services` akan aktif otomatis.

---

## Langkah 4 — Aktifkan Firebase Authentication
1. Di menu kiri Firebase Console, buka **Build → Authentication** lalu klik **Get started**.
2. Pada tab **Sign-in method**, aktifkan 2 provider berikut:
   - **Email/Password:** klik → aktifkan **Email/Password** → **Save**.
   - **Google:** klik → aktifkan **Enable** → pilih *Project support email* → **Save**.
3. Masih di pengaturan provider **Google**, buka bagian **Web SDK configuration** dan salin **Web client ID** (`*.apps.googleusercontent.com`).
4. Pastikan nilai `google_web_client_id` di `app/src/main/res/values/strings.xml` sudah sesuai dengan **Web client ID** dari project Firebase Anda:
   ```xml
   <string name="google_web_client_id" translatable="false">ISI_WEB_CLIENT_ID_ANDA.apps.googleusercontent.com</string>
   ```
   *(Penting: Web Client ID harus berasal dari project Firebase yang sama dengan `google-services.json`, agar token Google Sign-In diterima oleh Firebase Auth.)*

---

## Langkah 5 — Buat Database Cloud Firestore & Pasang Security Rules
1. Di menu kiri Firebase Console, buka **Build → Firestore Database** → klik **Create database**.
2. Pilih lokasi terdekat, misalnya **`asia-southeast2` (Jakarta)** atau **`asia-southeast1` (Singapore)**.
3. Pilih **Start in production mode** → klik **Create**.
4. Setelah database aktif, buka tab **Rules**, ganti isinya dengan aturan berikut agar setiap pengguna hanya bisa mengakses datanya sendiri, lalu klik **Publish**:

```javascript
rules_version = '2';

service cloud.firestore {
  match /databases/{database}/documents {
    match /users/{userId} {
      allow read, write: if request.auth != null && request.auth.uid == userId;

      match /transactions/{docId} {
        allow read, write: if request.auth != null && request.auth.uid == userId;
      }

      match /budgets/{docId} {
        allow read, write: if request.auth != null && request.auth.uid == userId;
      }

      match /savings_targets/{docId} {
        allow read, write: if request.auth != null && request.auth.uid == userId;
      }

      match /custom_menu_items/{docId} {
        allow read, write: if request.auth != null && request.auth.uid == userId;
      }
    }
  }
}
```

---

## Struktur Data di Cloud Firestore
Setelah pengguna login/daftar, aplikasi otomatis membuat struktur berikut di Firestore:

```text
users/{firebaseUid}
├── name, email, userType, authProvider, campusOrNote, photoUrl, createdAt, updatedAt
├── transactions/{remoteId}
│     amount, category, description, date, isExpense, updatedAt
├── budgets/{budget_YYYY_M}
│     totalBudget, currentBalance, balanceSetAt, cycleType, cycleIntervalDays,
│     cycleStartAt, brankasAmount, fixedCostAmount, isBrankasLocked,
│     paydayDay, month, year, nextPayday, carryOverAmount, carryOverDate,
│     leftoverCheckedDay, createdAt, updatedAt
├── savings_targets/{remoteId}
│     name, targetAmount, savedAmount, iconEmoji, isCompleted, createdAt, updatedAt
└── custom_menu_items/{remoteId}
      name, price, category, isTanggalTua, imageUrl, createdAt, updatedAt
```

> **Catatan foto lokal:** Foto struk transaksi (`imagePath`) dan foto profil galeri lokal tetap disimpan di penyimpanan perangkat (tidak diunggah karena belum menggunakan Firebase Storage). Foto profil akun Google (`https://...`) ikut tersinkron di field `photoUrl`.

---

## Cara Menguji Setelah Setup Selesai
1. Pastikan `app/google-services.json` sudah diletakkan di folder `app/`.
2. Build & jalankan aplikasi di emulator/HP.
3. Coba **Daftar Akun** dengan Email/Password atau **Masuk dengan Google**.
4. Catat 1 transaksi dan atur budget, lalu buka **Firebase Console → Firestore Database → Data** — pastikan dokumen muncul di bawah `users/{uid}/...`.
5. Coba login dengan akun yang sama di perangkat/emulator lain (atau setelah *Clear Storage*): seluruh budget, transaksi, target tabungan, dan menu kustom akan otomatis ditarik kembali ke aplikasi.
