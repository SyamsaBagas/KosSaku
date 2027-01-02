package com.bumbuhabang.kossaku.ui.auth

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.lifecycleScope
import com.bumbuhabang.kossaku.KosSakuApp
import com.bumbuhabang.kossaku.R
import com.bumbuhabang.kossaku.data.model.UserAccount
import com.bumbuhabang.kossaku.data.model.UserPersonaType
import com.bumbuhabang.kossaku.databinding.ActivityAuthBinding
import com.bumbuhabang.kossaku.ui.KosSakuDialog
import com.bumbuhabang.kossaku.ui.MainActivity
import com.bumbuhabang.kossaku.ui.UiMotion
import com.bumbuhabang.kossaku.util.AppPreferences
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import java.util.UUID
import kotlinx.coroutines.launch

class AuthActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAuthBinding
    private var currentModeIndex: Int = 0 // 0 = Masuk, 1 = Daftar Akun

    private val repository by lazy { (application as KosSakuApp).repository }
    private val credentialManager by lazy { CredentialManager.create(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        binding = ActivityAuthBinding.inflate(layoutInflater)
        setContentView(binding.root)

        val defaultMode = intent.getIntExtra(EXTRA_INITIAL_MODE, MODE_LOGIN).coerceIn(0, 1)
        currentModeIndex = savedInstanceState?.getInt(KEY_AUTH_MODE, defaultMode) ?: defaultMode

        binding.btnBackAuth.setOnClickListener { finish() }
        binding.tvSkipAuth.setOnClickListener { finish() }

        binding.segmentedAuthMode.setSegments(listOf("Masuk", "Daftar Akun"))
        switchAuthMode(currentModeIndex, animate = false)

        binding.segmentedAuthMode.setOnSegmentSelectedListener { index ->
            if (index != currentModeIndex) {
                switchAuthMode(index, animate = true)
            }
        }

        binding.tvSwitchAuthMode.setOnClickListener {
            val nextMode = if (currentModeIndex == 0) 1 else 0
            switchAuthMode(nextMode, animate = true)
        }

        binding.btnSubmitLogin.setOnClickListener { handleEmailLogin() }
        binding.btnSubmitRegister.setOnClickListener { handleEmailRegister() }
        binding.btnGoogleSignIn.setOnClickListener { launchGoogleSignInApi() }

        UiMotion.attachPressBounce(
            binding.btnSubmitLogin,
            binding.btnSubmitRegister,
            binding.btnGoogleSignIn,
            binding.tvSwitchAuthMode
        )
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_AUTH_MODE, currentModeIndex)
    }

    private fun switchAuthMode(index: Int, animate: Boolean) {
        val prev = currentModeIndex
        currentModeIndex = index.coerceIn(0, 1)
        binding.segmentedAuthMode.setSelectedIndex(currentModeIndex, animate = animate)

        val showLogin = currentModeIndex == 0
        val incoming = if (showLogin) binding.layoutLoginForm else binding.layoutRegisterForm
        val outgoing = if (showLogin) binding.layoutRegisterForm else binding.layoutLoginForm

        outgoing.animate().cancel()
        outgoing.visibility = View.GONE
        incoming.animate().cancel()
        incoming.visibility = View.VISIBLE

        if (animate && prev != currentModeIndex && binding.root.isLaidOut) {
            val offsetPx = 22f * resources.displayMetrics.density *
                if (currentModeIndex > prev) 1f else -1f
            incoming.translationX = offsetPx
            incoming.alpha = 0f
            incoming.animate()
                .translationX(0f)
                .alpha(1f)
                .setDuration(220L)
                .setInterpolator(UiMotion.sleekEaseOut)
                .start()
        } else {
            incoming.translationX = 0f
            incoming.alpha = 1f
        }

        binding.tvSwitchAuthMode.text = if (showLogin) {
            "Belum punya akun? Daftar sekarang"
        } else {
            "Sudah punya akun? Masuk di sini"
        }
    }

    private fun handleEmailLogin() {
        binding.tilLoginEmail.error = null
        binding.tilLoginPassword.error = null

        val email = binding.etLoginEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etLoginPassword.text?.toString().orEmpty()

        if (email.isBlank() || !email.contains("@")) {
            binding.tilLoginEmail.error = "Masukkan email yang valid"
            binding.etLoginEmail.requestFocus()
            return
        }
        if (password.isBlank()) {
            binding.tilLoginPassword.error = "Masukkan kata sandi"
            binding.etLoginPassword.requestFocus()
            return
        }

        setButtonsEnabled(false)
        lifecycleScope.launch {
            val result = repository.loginWithEmail(email, password)
            setButtonsEnabled(true)
            result.onSuccess { user ->
                onAuthSuccess(user, isNewRegistration = false)
            }.onFailure { err ->
                Toast.makeText(
                    this@AuthActivity,
                    err.message ?: "Gagal masuk ke akun",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun handleEmailRegister() {
        binding.tilRegName.error = null
        binding.tilRegEmail.error = null
        binding.tilRegPassword.error = null

        val name = binding.etRegName.text?.toString()?.trim().orEmpty()
        val email = binding.etRegEmail.text?.toString()?.trim().orEmpty()
        val password = binding.etRegPassword.text?.toString().orEmpty()
        val persona = getSelectedPersonaType()

        if (name.isBlank()) {
            binding.tilRegName.error = "Masukkan nama tampilan"
            binding.etRegName.requestFocus()
            return
        }
        if (email.isBlank() || !email.contains("@") || !email.contains(".")) {
            binding.tilRegEmail.error = "Masukkan alamat email yang valid"
            binding.etRegEmail.requestFocus()
            return
        }
        if (password.length < 6) {
            binding.tilRegPassword.error = "Kata sandi minimal 6 karakter"
            binding.etRegPassword.requestFocus()
            return
        }

        setButtonsEnabled(false)
        lifecycleScope.launch {
            val result = repository.registerWithEmail(name, email, password, persona)
            setButtonsEnabled(true)
            result.onSuccess { user ->
                onAuthSuccess(user, isNewRegistration = true)
            }.onFailure { err ->
                Toast.makeText(
                    this@AuthActivity,
                    err.message ?: "Gagal mendaftarkan akun",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun getSelectedPersonaType(): String {
        return when (binding.chipGroupPersona.checkedChipId) {
            R.id.chipPersonaPenabung -> UserPersonaType.MAHASISWA_PENABUNG
            R.id.chipPersonaPekerja -> UserPersonaType.PEKERJA_MUDA
            else -> UserPersonaType.MAHASISWA_PERANTAU
        }
    }

    /**
     * Memanggil Google Sign-In API resmi via Android Credential Manager + Google Identity Services.
     * Mengembalikan Google ID Token asli, email Gmail terverifikasi, nama tampilan, & foto profil Google.
     */
    private fun launchGoogleSignInApi() {
        val webClientId = getString(R.string.google_web_client_id).trim()
        if (webClientId.isBlank() || !webClientId.endsWith(".apps.googleusercontent.com")) {
            KosSakuDialog.showConfirm(
                context = this,
                title = "Google Client ID Belum Dipasang",
                message = "Untuk mengaktifkan login Gmail asli lewat Google Sign-In API:\n\n" +
                    "1. Buat OAuth Client ID (Android & Web) di Google Cloud Console untuk package com.bumbuhabang.kossaku\n\n" +
                    "2. Tempel Web Client ID (*.apps.googleusercontent.com) ke string 'google_web_client_id' di res/values/strings.xml lalu jalankan ulang aplikasi.",
                iconRes = R.drawable.ic_info_circle,
                tone = KosSakuDialog.Tone.INFO,
                positiveText = "Mengerti",
                negativeText = null
            )
            return
        }

        setButtonsEnabled(false)
        lifecycleScope.launch {
            try {
                val googleSignInOption = GetSignInWithGoogleOption.Builder(webClientId)
                    .setNonce(UUID.randomUUID().toString())
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleSignInOption)
                    .build()

                val response = credentialManager.getCredential(
                    context = this@AuthActivity,
                    request = request
                )
                val credential = response.credential
                if (credential is CustomCredential &&
                    credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleCredential = GoogleIdTokenCredential.createFrom(credential.data)
                    if (googleCredential.idToken.isBlank()) {
                        setButtonsEnabled(true)
                        Toast.makeText(
                            this@AuthActivity,
                            "Token autentikasi Google kosong. Coba lagi.",
                            Toast.LENGTH_LONG
                        ).show()
                        return@launch
                    }
                    completeGoogleSignIn(
                        email = googleCredential.id,
                        suggestedName = googleCredential.displayName,
                        photoUrl = googleCredential.profilePictureUri?.toString(),
                        idToken = googleCredential.idToken
                    )
                } else {
                    setButtonsEnabled(true)
                    Toast.makeText(
                        this@AuthActivity,
                        "Tipe kredensial Google tidak dikenali",
                        Toast.LENGTH_LONG
                    ).show()
                }
            } catch (_: GetCredentialCancellationException) {
                setButtonsEnabled(true)
            } catch (_: NoCredentialException) {
                setButtonsEnabled(true)
                Toast.makeText(
                    this@AuthActivity,
                    "Belum ada akun Google di perangkat ini. Masuk ke akun Google di Pengaturan Android atau gunakan login Email.",
                    Toast.LENGTH_LONG
                ).show()
            } catch (_: GoogleIdTokenParsingException) {
                setButtonsEnabled(true)
                Toast.makeText(
                    this@AuthActivity,
                    "Gagal memverifikasi data akun Google. Coba lagi.",
                    Toast.LENGTH_LONG
                ).show()
            } catch (e: GetCredentialException) {
                setButtonsEnabled(true)
                val detail = e.errorMessage?.toString().orEmpty()
                val msg = if (detail.contains("developer", ignoreCase = true) ||
                    detail.contains("10") ||
                    detail.contains("28436")
                ) {
                    "Konfigurasi Google OAuth (SHA-1 / Web Client ID) belum cocok di Google Cloud Console."
                } else {
                    "Gagal masuk dengan Google. Pastikan internet & Google Play Services aktif."
                }
                Toast.makeText(this@AuthActivity, msg, Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                setButtonsEnabled(true)
                Toast.makeText(
                    this@AuthActivity,
                    "Tidak dapat terhubung ke layanan Google Sign-In.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun completeGoogleSignIn(
        email: String,
        suggestedName: String?,
        photoUrl: String?,
        idToken: String?
    ) {
        val persona = getSelectedPersonaType()
        lifecycleScope.launch {
            val result = repository.signInWithGoogleAccount(
                email = email,
                suggestedName = suggestedName,
                userType = persona,
                photoUrl = photoUrl,
                idToken = idToken
            )
            setButtonsEnabled(true)
            result.onSuccess { user ->
                onAuthSuccess(user, isNewRegistration = false)
            }.onFailure { err ->
                Toast.makeText(
                    this@AuthActivity,
                    err.message ?: "Gagal autentikasi Google",
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    private fun onAuthSuccess(user: UserAccount, isNewRegistration: Boolean) {
        repository.setActiveUserIdImmediate(user.id)
        AppPreferences.syncSessionFromUser(this, user)
        val greeting = if (isNewRegistration) {
            "Akun berhasil dibuat! Selamat datang, ${user.name}"
        } else {
            "Selamat datang, ${user.name}"
        }
        Toast.makeText(this, greeting, Toast.LENGTH_SHORT).show()
        navigateToMain()
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        binding.btnSubmitLogin.isEnabled = enabled
        binding.btnSubmitRegister.isEnabled = enabled
        binding.btnGoogleSignIn.isEnabled = enabled
    }

    private fun navigateToMain() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    companion object {
        private const val KEY_AUTH_MODE = "auth_mode_index"
        const val EXTRA_INITIAL_MODE = "extra_initial_mode"
        const val MODE_LOGIN = 0
        const val MODE_REGISTER = 1
    }
}
