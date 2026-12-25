package com.bumbuhabang.kossaku.util

import android.content.Context
import androidx.appcompat.app.AppCompatDelegate

object AppPreferences {

    private const val PREFS_NAME = "kossaku_app_prefs"
    private const val KEY_DARK_MODE = "dark_mode_enabled"
    private const val KEY_PROFILE_NAME = "profile_name"
    private const val KEY_PROFILE_NOTE = "profile_note"
    private const val KEY_PROFILE_PHOTO_PATH = "profile_photo_path"
    private const val KEY_ONBOARDING_DISMISSED = "onboarding_guide_dismissed"
    private const val DEFAULT_PROFILE_NAME = "Anak Kos"

    fun isOnboardingDismissed(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_ONBOARDING_DISMISSED, false)
    }

    fun setOnboardingDismissed(context: Context, dismissed: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ONBOARDING_DISMISSED, dismissed)
            .apply()
    }

    fun isDarkMode(context: Context): Boolean {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_DARK_MODE, false)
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
        val saved = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_NAME, DEFAULT_PROFILE_NAME)
        return saved?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_PROFILE_NAME
    }

    fun setProfileName(context: Context, name: String) {
        val cleaned = name.trim().ifBlank { DEFAULT_PROFILE_NAME }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE_NAME, cleaned)
            .apply()
    }

    fun getProfileNote(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_NOTE, "")
            ?.trim()
            .orEmpty()
    }

    fun setProfileNote(context: Context, note: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILE_NOTE, note.trim())
            .apply()
    }

    fun getProfilePhotoPath(context: Context): String? {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PROFILE_PHOTO_PATH, null)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun setProfilePhotoPath(context: Context, path: String?) {
        val cleaned = path?.trim()?.takeIf { it.isNotEmpty() }
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        if (cleaned != null) {
            editor.putString(KEY_PROFILE_PHOTO_PATH, cleaned)
        } else {
            editor.remove(KEY_PROFILE_PHOTO_PATH)
        }
        editor.apply()
    }
}
