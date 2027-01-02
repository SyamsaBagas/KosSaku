package com.bumbuhabang.kossaku.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate
import com.bumbuhabang.kossaku.data.model.UserAccount
import com.bumbuhabang.kossaku.data.model.UserPersonaType

object AppPreferences {

    private const val PREFS_NAME = "kossaku_app_prefs"
    private const val KEY_DARK_MODE = "dark_mode_enabled"
    private const val KEY_REDUCED_MOTION = "reduced_motion_enabled"
    private const val KEY_CURRENT_USER_ID = "logged_in_user_id"
    private const val KEY_CURRENT_USER_EMAIL = "logged_in_user_email"
    private const val KEY_CURRENT_USER_PROVIDER = "logged_in_user_provider"
    private const val KEY_CURRENT_USER_TYPE = "logged_in_user_type"
    private const val KEY_PROFILE_NAME = "profile_name"
    private const val KEY_PROFILE_NOTE = "profile_note"
    private const val KEY_PROFILE_PHOTO_PATH = "profile_photo_path"
    private const val KEY_PROFILE_GENDER = "profile_gender"
    private const val KEY_PROFILE_BIRTHDATE = "profile_birthdate"
    private const val KEY_PROFILE_PHONE = "profile_phone"
    private const val KEY_ONBOARDING_DISMISSED = "onboarding_guide_dismissed"
    private const val DEFAULT_PROFILE_NAME = "Anak Kos"

    fun getCurrentUserId(context: Context): Long {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_CURRENT_USER_ID, -1L)
    }

    fun getActiveUserIdOrGuest(context: Context): Long {
        return getCurrentUserId(context).takeIf { it > 0L } ?: 0L
    }

    fun isLoggedIn(context: Context): Boolean = getCurrentUserId(context) > 0L

    fun syncSessionFromUser(context: Context, user: UserAccount) {
        val defaultNote = user.campusOrNote.ifBlank { UserPersonaType.label(user.userType) }
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        editor.putLong(KEY_CURRENT_USER_ID, user.id)
        editor.putString(KEY_CURRENT_USER_EMAIL, user.email)
        editor.putString(KEY_CURRENT_USER_PROVIDER, user.authProvider)
        editor.putString(KEY_CURRENT_USER_TYPE, user.userType)
        editor.putString(scopedKey(KEY_PROFILE_NAME, user.id), user.name.ifBlank { DEFAULT_PROFILE_NAME })
        editor.putString(scopedKey(KEY_PROFILE_NOTE, user.id), defaultNote)
        if (!user.photoPath.isNullOrBlank()) {
            editor.putString(scopedKey(KEY_PROFILE_PHOTO_PATH, user.id), user.photoPath)
        } else {
            editor.remove(scopedKey(KEY_PROFILE_PHOTO_PATH, user.id))
        }
        editor.commit()
    }

    fun clearCurrentUserSession(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CURRENT_USER_ID)
            .remove(KEY_CURRENT_USER_EMAIL)
            .remove(KEY_CURRENT_USER_PROVIDER)
            .remove(KEY_CURRENT_USER_TYPE)
            .commit()
    }

    fun getCurrentUserEmail(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT_USER_EMAIL, "")
            ?.trim()
            .orEmpty()
    }

    fun getCurrentUserProvider(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT_USER_PROVIDER, "EMAIL")
            ?.trim()
            .orEmpty()
    }

    fun getCurrentUserType(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_CURRENT_USER_TYPE, UserPersonaType.MAHASISWA_PERANTAU)
            ?.trim()
            .orEmpty()
    }

    private fun scopedKey(base: String, userId: Long): String {
        return if (userId > 0L) "${base}_u$userId" else base
    }

    fun isOnboardingDismissed(context: Context): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return prefs.getBoolean(scopedKey(KEY_ONBOARDING_DISMISSED, uid), false)
    }

    fun setOnboardingDismissed(context: Context, dismissed: Boolean) {
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(scopedKey(KEY_ONBOARDING_DISMISSED, uid), dismissed)
            .apply()
    }

    fun isDarkMode(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_MODE, false)
    }

    fun isReducedMotion(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_REDUCED_MOTION, false)
    }

    fun setReducedMotion(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_REDUCED_MOTION, enabled)
            .apply()
    }

    fun setDarkMode(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_DARK_MODE, enabled)
            .commit()
        applyTheme(context)
    }

    fun applyTheme(context: Context) {
        val mode = if (isDarkMode(context)) {
            AppCompatDelegate.MODE_NIGHT_YES
        } else {
            AppCompatDelegate.MODE_NIGHT_NO
        }
        AppCompatDelegate.setDefaultNightMode(mode)
    }

    fun getProfileName(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        val saved = prefs.getString(scopedKey(KEY_PROFILE_NAME, uid), null)
            ?: prefs.getString(KEY_PROFILE_NAME, DEFAULT_PROFILE_NAME)
        return saved?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PROFILE_NAME
    }

    fun setProfileName(context: Context, name: String) {
        val cleaned = name.trim().ifBlank { DEFAULT_PROFILE_NAME }
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scopedKey(KEY_PROFILE_NAME, uid), cleaned)
            .apply()
    }

    fun getProfileNote(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return (prefs.getString(scopedKey(KEY_PROFILE_NOTE, uid), null)
            ?: prefs.getString(KEY_PROFILE_NOTE, ""))
            ?.trim()
            .orEmpty()
    }

    fun setProfileNote(context: Context, note: String) {
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scopedKey(KEY_PROFILE_NOTE, uid), note.trim())
            .apply()
    }

    fun getProfilePhotoPath(context: Context): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return prefs.getString(scopedKey(KEY_PROFILE_PHOTO_PATH, uid), null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun setProfilePhotoPath(context: Context, path: String?) {
        val cleaned = path?.trim()?.takeIf { it.isNotEmpty() }
        val uid = getCurrentUserId(context)
        val key = scopedKey(KEY_PROFILE_PHOTO_PATH, uid)
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (cleaned != null) {
            editor.putString(key, cleaned)
        } else {
            editor.remove(key)
        }
        editor.apply()
    }

    fun getProfileGender(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return prefs.getString(scopedKey(KEY_PROFILE_GENDER, uid), "")?.trim().orEmpty()
    }

    fun setProfileGender(context: Context, gender: String) {
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scopedKey(KEY_PROFILE_GENDER, uid), gender.trim())
            .apply()
    }

    fun getProfileBirthDate(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return prefs.getString(scopedKey(KEY_PROFILE_BIRTHDATE, uid), "")?.trim().orEmpty()
    }

    fun setProfileBirthDate(context: Context, birthDate: String) {
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scopedKey(KEY_PROFILE_BIRTHDATE, uid), birthDate.trim())
            .apply()
    }

    fun getProfilePhone(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val uid = getCurrentUserId(context)
        return prefs.getString(scopedKey(KEY_PROFILE_PHONE, uid), "")?.trim().orEmpty()
    }

    fun setProfilePhone(context: Context, phone: String) {
        val uid = getCurrentUserId(context)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(scopedKey(KEY_PROFILE_PHONE, uid), phone.trim())
            .apply()
    }
}
